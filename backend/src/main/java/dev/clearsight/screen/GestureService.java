package dev.clearsight.screen;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.api.ApiException;
import dev.clearsight.audit.AuditLog;
import dev.clearsight.bybit.BybitClient;
import dev.clearsight.jdbc.SqlTime;
import dev.clearsight.notice.NoticeService;
import dev.clearsight.order.PollTransition;
import dev.clearsight.pairing.DeviceSessions;
import dev.clearsight.release.ReleaseService;

@Service
public class GestureService {

    private final DeviceSessions sessions;
    private final ScreenModelService screens;
    private final NoticeService notices;
    private final ReleaseService releases;
    private final BybitClient bybit;
    private final AuditLog audit;
    private final ObjectMapper json;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    public GestureService(
            DeviceSessions sessions,
            ScreenModelService screens,
            NoticeService notices,
            ReleaseService releases,
            BybitClient bybit,
            AuditLog audit,
            ObjectMapper json,
            JdbcClient jdbc,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        this.sessions = sessions;
        this.screens = screens;
        this.notices = notices;
        this.releases = releases;
        this.bybit = bybit;
        this.audit = audit;
        this.json = json;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
    }

    public Map<String, Object> handle(DeviceSessions.Session session, String orderId, Integer screenVersion, String action, Long clientHoldMs, Instant now) {
        String resolved = orderId == null || orderId.isBlank() ? session.focusOrderId() : orderId;
        return switch (action == null ? "" : action) {
            case "SWIPE_DOWN", "SWIPE_UP" -> swipe(session, action);
            case "DOUBLE_CLICK" -> cancel(session);
            case "CLICK" -> click(session, resolved, screenVersion, now);
            case "LONG_PRESS_START" -> start(session, resolved, now);
            case "LONG_PRESS_END" -> end(session, resolved, screenVersion, clientHoldMs, now);
            default -> throw ApiException.validation("action");
        };
    }

    private Map<String, Object> swipe(DeviceSessions.Session session, String action) {
        List<String> ids = screens.rotation(session.sandboxId());
        if (!ids.isEmpty()) {
            int index = ids.indexOf(session.focusOrderId());
            int next = "SWIPE_DOWN".equals(action)
                    ? (index < 0 ? 0 : (index + 1) % ids.size())
                    : (index < 0 ? ids.size() - 1 : (index - 1 + ids.size()) % ids.size());
            String orderId = ids.get(next);
            sessions.focus(session.tokenHash(), orderId, screens.screenVersion(session.sandboxId(), orderId));
        }
        return accepted("FOCUS", session);
    }

    private Map<String, Object> cancel(DeviceSessions.Session session) {
        sessions.clearArm(session.tokenHash());
        sessions.clearPress(session.tokenHash());
        return accepted("CANCELLED", session);
    }

    private Map<String, Object> click(DeviceSessions.Session session, String orderId, Integer screenVersion, Instant now) {
        ScreenModelService.GlassesOrder order = require(session, orderId);
        if (PollTransition.BLOCKED.equals(order.state())) {
            NoticeService.Result result = notices.send(session, order, now);
            return accepted(result == NoticeService.Result.SENT ? "NOTICE_SENT" : "IGNORED", session);
        }
        if (PollTransition.REVIEW.equals(order.state())) {
            throw ApiException.notReleasable();
        }
        if (PollTransition.RELEASE_FAILED.equals(order.state())) {
            boolean recovered = recheck(session, order);
            return accepted(recovered ? "RELEASED" : "RECHECKED", session);
        }
        if (!PollTransition.SAFE.equals(order.state())) {
            throw ApiException.notReleasable();
        }
        if (screenVersion != null && screenVersion != order.screenVersion()) {
            throw ApiException.staleScreen();
        }
        boolean armed = session.armedUntil() != null
                && order.id().equals(session.armedOrderId())
                && session.armedScreenVersion() != null;
        if (!armed) {
            sessions.arm(session.tokenHash(), order.id(), order.screenVersion(), now.plusSeconds(5));
            return accepted("ARMED", session);
        }
        if (!session.armedUntil().isAfter(now)) {
            sessions.clearArm(session.tokenHash());
            throw ApiException.confirmExpired();
        }
        if (session.armedScreenVersion() != order.screenVersion() || (screenVersion != null && screenVersion != order.screenVersion())) {
            throw ApiException.staleScreen();
        }
        releases.finish(session, order.id(), order.screenVersion(), "CONFIRM", null, now);
        return accepted("RELEASED", session);
    }

    private Map<String, Object> start(DeviceSessions.Session session, String orderId, Instant now) {
        ScreenModelService.GlassesOrder order = require(session, orderId);
        if (!PollTransition.SAFE.equals(order.state())) {
            throw ApiException.notReleasable();
        }
        sessions.press(session.tokenHash(), now);
        return accepted("HOLDING", session);
    }

    private Map<String, Object> end(DeviceSessions.Session session, String orderId, Integer screenVersion, Long clientHoldMs, Instant now) {
        ScreenModelService.GlassesOrder order = require(session, orderId);
        if (!PollTransition.SAFE.equals(order.state())) {
            throw ApiException.notReleasable();
        }
        if (screenVersion == null || screenVersion != order.screenVersion()) {
            throw ApiException.staleScreen();
        }
        long held = session.pressStartedAt() == null ? 0 : Duration.between(session.pressStartedAt(), now).toMillis();
        long client = clientHoldMs == null ? 0 : clientHoldMs;
        sessions.clearPress(session.tokenHash());
        if (held < 1800 || client < 2000) {
            throw ApiException.holdTooShort(held);
        }
        releases.finish(session, order.id(), order.screenVersion(), "HOLD", client, now);
        return accepted("RELEASED", session);
    }

    private boolean recheck(DeviceSessions.Session session, ScreenModelService.GlassesOrder order) {
        if (bybit.info(session.sandboxId(), order.id()).status() != 50) {
            return false;
        }
        return Boolean.TRUE.equals(tx.execute(status -> {
            Integer version = jdbc.sql("""
                    update orders
                    set state = 'RELEASED', bybit_status = 50, screen_version = screen_version + 1, updated_at = :now
                    where sandbox_id = :sandboxId and id = :id and state = 'RELEASE_FAILED'
                    returning screen_version
                    """)
                    .param("now", SqlTime.offset(Instant.now()))
                    .param("sandboxId", session.sandboxId())
                    .param("id", order.id())
                    .query(Integer.class)
                    .optional()
                    .orElse(null);
            if (version == null) {
                return false;
            }
            ObjectNode data = json.createObjectNode();
            data.put("from", PollTransition.RELEASE_FAILED);
            data.put("to", PollTransition.RELEASED);
            data.put("reason", "RECHECK");
            audit.append(session.sandboxId(), order.id(), "GLASSES", "STATE", data);
            sessions.noteScreen(session.tokenHash(), version);
            return true;
        }));
    }

    private ScreenModelService.GlassesOrder require(DeviceSessions.Session session, String orderId) {
        if (orderId == null) {
            throw ApiException.notReleasable();
        }
        return screens.order(session.sandboxId(), orderId).orElseThrow(ApiException::notReleasable);
    }

    private Map<String, Object> accepted(String result, DeviceSessions.Session session) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("accepted", true);
        body.put("result", result);
        body.put("screen", screens.current(session));
        return body;
    }
}

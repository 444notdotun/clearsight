package dev.clearsight.service.impl;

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

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.client.BybitClient;
import dev.clearsight.data.SqlTime;
import java.time.Clock;

import dev.clearsight.data.model.GlassesOrder;
import dev.clearsight.dto.request.GestureRequest;
import dev.clearsight.dto.response.GestureResponse;
import dev.clearsight.service.GestureService;
import dev.clearsight.service.NoticeService;
import dev.clearsight.service.PairingService;
import dev.clearsight.service.ScreenService;
import dev.clearsight.data.model.PollTransition;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.service.ReleaseService;
import jakarta.servlet.http.HttpServletRequest;
import dev.clearsight.exception.ConfirmExpiredException;
import dev.clearsight.exception.HoldTooShortException;
import dev.clearsight.exception.NotReleasableException;
import dev.clearsight.exception.StaleScreenException;
import dev.clearsight.exception.ValidationFailedException;

@Service
public class GestureServiceImpl implements GestureService {

    private final DeviceSessions sessions;
    private final ScreenService screens;
    private final NoticeService notices;
    private final ReleaseService releases;
    private final BybitClient bybit;
    private final AuditLog audit;
    private final ObjectMapper json;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final PairingService pairing;
    private final Clock clock;

    public GestureServiceImpl(
            DeviceSessions sessions,
            ScreenService screens,
            NoticeService notices,
            ReleaseService releases,
            BybitClient bybit,
            AuditLog audit,
            ObjectMapper json,
            JdbcClient jdbc,
            org.springframework.transaction.PlatformTransactionManager transactions,
            PairingService pairing,
            Clock clock) {
        this.sessions = sessions;
        this.screens = screens;
        this.notices = notices;
        this.releases = releases;
        this.bybit = bybit;
        this.audit = audit;
        this.json = json;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
        this.pairing = pairing;
        this.clock = clock;
    }

    @Override
    public GestureResponse handle(HttpServletRequest request, GestureRequest body) {
        return handle(pairing.requireSession(request), body.orderId(), body.screenVersion(), body.action(), body.clientHoldMs(), clock.instant());
    }

    public GestureResponse handle(DeviceSessions.Session session, String orderId, Integer screenVersion, String action, Long clientHoldMs, Instant now) {
        String resolved = orderId == null || orderId.isBlank() ? session.focusOrderId() : orderId;
        return switch (action == null ? "" : action) {
            case "SWIPE_DOWN", "SWIPE_UP" -> swipe(session, action);
            case "DOUBLE_CLICK" -> cancel(session);
            case "CLICK" -> click(session, resolved, screenVersion, now);
            case "LONG_PRESS_START" -> start(session, resolved, now);
            case "LONG_PRESS_END" -> end(session, resolved, screenVersion, clientHoldMs, now);
            default -> throw new ValidationFailedException("action");
        };
    }

    private GestureResponse swipe(DeviceSessions.Session session, String action) {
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

    private GestureResponse cancel(DeviceSessions.Session session) {
        sessions.clearArm(session.tokenHash());
        sessions.clearPress(session.tokenHash());
        return accepted("CANCELLED", session);
    }

    private GestureResponse click(DeviceSessions.Session session, String orderId, Integer screenVersion, Instant now) {
        GlassesOrder order = require(session, orderId);
        if (PollTransition.BLOCKED.equals(order.state())) {
            NoticeService.Result result = notices.send(session, order, now);
            return accepted(result == NoticeService.Result.SENT ? "NOTICE_SENT" : "IGNORED", session);
        }
        if (PollTransition.REVIEW.equals(order.state())) {
            throw new NotReleasableException();
        }
        if (PollTransition.RELEASE_FAILED.equals(order.state())) {
            boolean recovered = recheck(session, order);
            return accepted(recovered ? "RELEASED" : "RECHECKED", session);
        }
        if (!PollTransition.SAFE.equals(order.state())) {
            throw new NotReleasableException();
        }
        if (screenVersion != null && screenVersion != order.screenVersion()) {
            throw new StaleScreenException();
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
            throw new ConfirmExpiredException();
        }
        if (session.armedScreenVersion() != order.screenVersion() || (screenVersion != null && screenVersion != order.screenVersion())) {
            throw new StaleScreenException();
        }
        releases.finish(session, order.id(), order.screenVersion(), "CONFIRM", null, now);
        return accepted("RELEASED", session);
    }

    private GestureResponse start(DeviceSessions.Session session, String orderId, Instant now) {
        GlassesOrder order = require(session, orderId);
        if (!PollTransition.SAFE.equals(order.state())) {
            throw new NotReleasableException();
        }
        sessions.press(session.tokenHash(), now);
        return accepted("HOLDING", session);
    }

    private GestureResponse end(DeviceSessions.Session session, String orderId, Integer screenVersion, Long clientHoldMs, Instant now) {
        GlassesOrder order = require(session, orderId);
        if (!PollTransition.SAFE.equals(order.state())) {
            throw new NotReleasableException();
        }
        if (screenVersion == null || screenVersion != order.screenVersion()) {
            throw new StaleScreenException();
        }
        long held = session.pressStartedAt() == null ? 0 : Duration.between(session.pressStartedAt(), now).toMillis();
        long client = clientHoldMs == null ? 0 : clientHoldMs;
        sessions.clearPress(session.tokenHash());
        if (held < 1800 || client < 2000) {
            throw new HoldTooShortException(held);
        }
        releases.finish(session, order.id(), order.screenVersion(), "HOLD", client, now);
        return accepted("RELEASED", session);
    }

    private boolean recheck(DeviceSessions.Session session, GlassesOrder order) {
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

    private GlassesOrder require(DeviceSessions.Session session, String orderId) {
        if (orderId == null) {
            throw new NotReleasableException();
        }
        return screens.order(session.sandboxId(), orderId).orElseThrow(NotReleasableException::new);
    }

    private GestureResponse accepted(String result, DeviceSessions.Session session) {
        return new GestureResponse(true, result, screens.current(session));
    }
}

package dev.clearsight.service.impl;

import java.time.Instant;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.client.BybitClient;
import dev.clearsight.exception.FinishTimeoutException;
import dev.clearsight.data.SqlTime;
import dev.clearsight.data.model.PollTransition;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.data.repository.OrderRepository;
import dev.clearsight.dto.response.ReleaseProbeResponse;
import dev.clearsight.exception.NotReleasableException;
import dev.clearsight.exception.SandboxNotFoundException;
import dev.clearsight.service.ReleaseService;
import dev.clearsight.service.SandboxAccessService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class ReleaseServiceImpl implements ReleaseService {

    private final JdbcClient jdbc;
    private final BybitClient bybit;
    private final AuditLog audit;
    private final DeviceSessions sessions;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final SandboxAccessService access;
    private final OrderRepository orders;

    public ReleaseServiceImpl(
            JdbcClient jdbc,
            BybitClient bybit,
            AuditLog audit,
            DeviceSessions sessions,
            ObjectMapper json,
            PlatformTransactionManager transactions,
            SandboxAccessService access,
            OrderRepository orders) {
        this.jdbc = jdbc;
        this.bybit = bybit;
        this.audit = audit;
        this.sessions = sessions;
        this.json = json;
        this.tx = new TransactionTemplate(transactions);
        this.access = access;
        this.orders = orders;
    }

    @Override
    public ReleaseProbeResponse probe(HttpServletRequest request, String sandboxId, String orderId) {
        access.require(request, sandboxId);
        OrderRepository.Projection order = orders.find(sandboxId, orderId).orElseThrow(SandboxNotFoundException::new);
        rejectUnlessReleasable(order);
        return new ReleaseProbeResponse(true, false);
    }

    private void rejectUnlessReleasable(OrderRepository.Projection order) {
        if (!"SAFE".equals(order.state()) || order.bybitStatus() != 20) {
            throw new NotReleasableException();
        }
    }

    @Override
    public void finish(DeviceSessions.Session session, String orderId, int screenVersion, String mode, Long clientHoldMs, Instant now) {
        int live = bybit.info(session.sandboxId(), orderId).status();
        if (live != 20) {
            throw new NotReleasableException();
        }
        boolean claimed = Boolean.TRUE.equals(tx.execute(status -> claim(session, orderId, screenVersion, mode, clientHoldMs, now)));
        if (!claimed) {
            throw new NotReleasableException();
        }
        try {
            bybit.finish(session.sandboxId(), orderId);
            mark(session, orderId, PollTransition.RELEASED, 50);
        } catch (FinishTimeoutException ex) {
            recover(session, orderId);
        } catch (RuntimeException ex) {
            recover(session, orderId);
        }
    }

    private boolean claim(DeviceSessions.Session session, String orderId, int screenVersion, String mode, Long clientHoldMs, Instant now) {
        Integer version = jdbc.sql("""
                update orders
                set state = 'RELEASING', screen_version = screen_version + 1, updated_at = :now
                where sandbox_id = :sandboxId and id = :id
                  and state = 'SAFE' and bybit_status = 20 and screen_version = :expected
                returning screen_version
                """)
                .param("now", SqlTime.offset(now))
                .param("sandboxId", session.sandboxId())
                .param("id", orderId)
                .param("expected", screenVersion)
                .query(Integer.class)
                .optional()
                .orElse(null);
        if (version == null) {
            return false;
        }
        jdbc.sql("""
                insert into release_calls (sandbox_id, order_id) values (:sandboxId, :id)
                """)
                .param("sandboxId", session.sandboxId())
                .param("id", orderId)
                .update();
        ObjectNode data = json.createObjectNode();
        data.put("mode", mode);
        if (clientHoldMs != null) {
            data.put("clientHoldMs", clientHoldMs);
        }
        audit.append(session.sandboxId(), orderId, "GLASSES", "RELEASE", data);
        sessions.clearArm(session.tokenHash());
        sessions.noteScreen(session.tokenHash(), version);
        return true;
    }

    private void recover(DeviceSessions.Session session, String orderId) {
        try {
            int status = bybit.info(session.sandboxId(), orderId).status();
            if (status == 50) {
                mark(session, orderId, PollTransition.RELEASED, 50);
                return;
            }
        } catch (RuntimeException ignored) {
            // The re-read failed. Leave the order as a failed release and do not call finish again.
        }
        mark(session, orderId, PollTransition.RELEASE_FAILED, 20);
    }

    private void mark(DeviceSessions.Session session, String orderId, String state, int bybitStatus) {
        tx.executeWithoutResult(status -> {
            Integer version = jdbc.sql("""
                    update orders
                    set state = :state, bybit_status = :bybitStatus, screen_version = screen_version + 1, updated_at = :now
                    where sandbox_id = :sandboxId and id = :id and state = 'RELEASING'
                    returning screen_version
                    """)
                    .param("state", state)
                    .param("bybitStatus", bybitStatus)
                    .param("now", SqlTime.offset(Instant.now()))
                    .param("sandboxId", session.sandboxId())
                    .param("id", orderId)
                    .query(Integer.class)
                    .optional()
                    .orElse(null);
            if (version == null) {
                return;
            }
            ObjectNode data = json.createObjectNode();
            data.put("from", PollTransition.RELEASING);
            data.put("to", state);
            data.put("reason", "RELEASE");
            audit.append(session.sandboxId(), orderId, "GLASSES", "STATE", data);
            sessions.noteScreen(session.tokenHash(), version);
        });
    }
}

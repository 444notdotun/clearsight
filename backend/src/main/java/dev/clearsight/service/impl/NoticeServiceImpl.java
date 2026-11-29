package dev.clearsight.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.client.BybitClient;
import dev.clearsight.data.SqlTime;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.data.model.GlassesOrder;
import dev.clearsight.service.NoticeService;

@Service
public class NoticeServiceImpl implements NoticeService {

    private final JdbcClient jdbc;
    private final BybitClient bybit;
    private final AuditLog audit;
    private final DeviceSessions sessions;
    private final ObjectMapper json;

    public NoticeServiceImpl(JdbcClient jdbc, BybitClient bybit, AuditLog audit, DeviceSessions sessions, ObjectMapper json) {
        this.jdbc = jdbc;
        this.bybit = bybit;
        this.audit = audit;
        this.sessions = sessions;
        this.json = json;
    }

    @Override
    @Transactional
    public NoticeService.Result send(DeviceSessions.Session session, GlassesOrder order, Instant now) {
        if (order.noticeSentAt() != null && Duration.between(order.noticeSentAt(), now).toMillis() < 60_000) {
            return NoticeService.Result.IGNORED;
        }
        String msgUuid = UUID.randomUUID().toString();
        String message = template(order.reason(), last4(order.id()));
        bybit.sendMessage(session.sandboxId(), order.id(), msgUuid, message);
        Integer version = jdbc.sql("""
                update orders
                set notice_sent_at = :now, screen_version = screen_version + 1, updated_at = :now
                where sandbox_id = :sandboxId and id = :id
                returning screen_version
                """)
                .param("now", SqlTime.offset(now))
                .param("sandboxId", session.sandboxId())
                .param("id", order.id())
                .query(Integer.class)
                .single();
        ObjectNode data = json.createObjectNode();
        data.put("rule", order.reason() == null ? "" : order.reason());
        data.put("msgUuid", msgUuid);
        audit.append(session.sandboxId(), order.id(), "GLASSES", "NOTICE_SENT", data);
        sessions.noteScreen(session.tokenHash(), version);
        return NoticeService.Result.SENT;
    }

    static String template(String reason, String last4) {
        return switch (reason == null ? "" : reason) {
            case "R1" -> "Hi, the amount received for order " + last4
                    + " does not match. Please send the exact amount from your own account.";
            case "R3" -> "Hi, this payment was already used on another order. Please send a new transfer for order "
                    + last4 + ".";
            case "R4" -> "Hi, the transfer for order " + last4 + " is older than the order. Please send a new transfer.";
            case "R2" -> "Hi, the name on the payment for order " + last4
                    + " does not match the order. Please pay from the account name on the order.";
            default -> "Hi, please complete payment for order " + last4 + " from your own account.";
        };
    }

    private static String last4(String orderId) {
        return orderId.substring(orderId.length() - 4);
    }
}

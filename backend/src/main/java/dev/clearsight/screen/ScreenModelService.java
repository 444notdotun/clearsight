package dev.clearsight.screen;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import dev.clearsight.pairing.DeviceSessions;

@Service
public class ScreenModelService {

    private static final Logger log = LoggerFactory.getLogger(ScreenModelService.class);
    private static final DateTimeFormatter WAT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Africa/Lagos"));

    private final JdbcClient jdbc;
    private final DeviceSessions sessions;

    public ScreenModelService(JdbcClient jdbc, DeviceSessions sessions) {
        this.jdbc = jdbc;
        this.sessions = sessions;
    }

    public record GlassesOrder(
            String id,
            String state,
            String reason,
            String buyer,
            String quantity,
            Long amountKobo,
            Integer namePercent,
            int bybitStatus,
            int screenVersion,
            Instant noticeSentAt,
            String payer,
            Long paidKobo) {
    }

    public Optional<Map<String, Object>> poll(DeviceSessions.Session session, Integer since) {
        DeviceSessions.Session current = reload(session);
        GlassesOrder order = order(current.sandboxId(), current.focusOrderId()).orElse(null);
        int seen = current.focusScreenVersion() == null ? -1 : current.focusScreenVersion();
        int live = order == null ? 0 : order.screenVersion();
        if (order != null && seen != live) {
            sessions.noteScreen(current.tokenHash(), live);
            current = reload(session);
        }
        if (since != null && since == current.version()) {
            return Optional.empty();
        }
        return Optional.of(model(current, order));
    }

    public Map<String, Object> current(DeviceSessions.Session session) {
        DeviceSessions.Session current = reload(session);
        GlassesOrder order = order(current.sandboxId(), current.focusOrderId()).orElse(null);
        return model(current, order);
    }

    public Optional<GlassesOrder> order(String sandboxId, String orderId) {
        if (orderId == null) {
            return Optional.empty();
        }
        return jdbc.sql("""
                select o.id, o.state, o.state_reason, o.buyer_real_name, o.quantity, o.amount_kobo,
                       o.name_score, o.bybit_status, o.screen_version, o.notice_sent_at,
                       c.sender_name, c.amount_kobo as paid_kobo
                from orders o
                left join lateral (
                    select sender_name, amount_kobo from bank_credits
                    where sandbox_id = o.sandbox_id and bound_order_id = o.id
                    order by created_at desc
                    limit 1
                ) c on true
                where o.sandbox_id = :sandboxId and o.id = :id
                """)
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .query((rs, row) -> new GlassesOrder(
                        rs.getString("id"),
                        rs.getString("state"),
                        rs.getString("state_reason"),
                        rs.getString("buyer_real_name"),
                        rs.getString("quantity"),
                        rs.getObject("amount_kobo") == null ? null : rs.getLong("amount_kobo"),
                        percent(rs.getBigDecimal("name_score")),
                        rs.getInt("bybit_status"),
                        rs.getInt("screen_version"),
                        rs.getTimestamp("notice_sent_at") == null ? null : rs.getTimestamp("notice_sent_at").toInstant(),
                        rs.getString("sender_name"),
                        rs.getObject("paid_kobo") == null ? null : rs.getLong("paid_kobo")))
                .optional();
    }

    public List<String> rotation(String sandboxId) {
        return jdbc.sql("""
                select id from orders
                where sandbox_id = :sandboxId
                  and state not in ('CLOSED', 'RELEASED', 'RELEASED_EXTERNALLY')
                order by id
                """)
                .param("sandboxId", sandboxId)
                .query(String.class)
                .list();
    }

    public int screenVersion(String sandboxId, String orderId) {
        return jdbc.sql("select screen_version from orders where sandbox_id = :sandboxId and id = :id")
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .query(Integer.class)
                .optional()
                .orElse(0);
    }

    private Map<String, Object> model(DeviceSessions.Session session, GlassesOrder order) {
        boolean armed = order != null
                && session.armedUntil() != null
                && session.armedUntil().isAfter(Instant.now())
                && order.id().equals(session.armedOrderId())
                && session.armedScreenVersion() != null
                && session.armedScreenVersion() == order.screenVersion();
        ScreenCopy.Card card = order == null
                ? ScreenCopy.empty()
                : ScreenCopy.render(new ScreenCopy.View(
                        order.state(),
                        order.reason(),
                        order.id(),
                        order.buyer(),
                        order.payer(),
                        order.quantity(),
                        order.amountKobo(),
                        order.paidKobo(),
                        order.namePercent(),
                        armed,
                        order.noticeSentAt() == null ? null : WAT.format(order.noticeSentAt())));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", session.version());
        body.put("screenVersion", order == null ? 0 : order.screenVersion());
        body.put("screen", card.id());
        body.put("orderId", order == null ? null : order.id());
        body.put("header", block(card.header(), 4));
        body.put("body", block(card.body(), 3));
        body.put("hint", block(card.hint(), 2));
        Map<String, Object> inputs = new LinkedHashMap<>();
        inputs.put("CLICK", card.click());
        inputs.put("SWIPE_DOWN", "NEXT_ORDER");
        inputs.put("SWIPE_UP", "PREV_ORDER");
        inputs.put("DOUBLE_CLICK", "S8c".equals(card.id()) ? "CANCEL" : "EXIT");
        inputs.put("LONG_PRESS", card.longPress());
        body.put("inputs", inputs);
        body.put("releaseLocked", card.releaseLocked());
        log.info("SCREEN {} v{}", card.id(), body.get("screenVersion"));
        return body;
    }

    private static Map<String, Object> block(String text, int brightness) {
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("text", text);
        block.put("brightness", brightness);
        return block;
    }

    private DeviceSessions.Session reload(DeviceSessions.Session session) {
        return sessions.find(session.tokenHash()).orElse(session);
    }

    static Integer percent(BigDecimal score) {
        if (score == null) {
            return null;
        }
        return score.movePointRight(2).setScale(0, RoundingMode.DOWN).intValue();
    }
}

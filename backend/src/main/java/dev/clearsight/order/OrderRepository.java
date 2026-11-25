package dev.clearsight.order;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.bybit.MockBybitRepository;
import dev.clearsight.jdbc.SqlTime;
import dev.clearsight.money.Kobo;

@Repository
public class OrderRepository {

    private final JdbcClient jdbc;
    private final com.fasterxml.jackson.databind.ObjectMapper json;

    public OrderRepository(JdbcClient jdbc, com.fasterxml.jackson.databind.ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record Projection(String id, Integer amountKobo, int bybitStatus, String state, String reason, int screenVersion) {
    }

    public Optional<Projection> find(String sandboxId, String orderId) {
        return jdbc.sql("""
                select id, amount_kobo, bybit_status, state, state_reason, screen_version
                from orders where sandbox_id = :sandboxId and id = :id
                """)
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .query((rs, row) -> new Projection(
                        rs.getString("id"),
                        rs.getObject("amount_kobo") == null ? null : rs.getInt("amount_kobo"),
                        rs.getInt("bybit_status"),
                        rs.getString("state"),
                        rs.getString("state_reason"),
                        rs.getInt("screen_version")))
                .optional();
    }

    public void project(String sandboxId, MockBybitRepository.MockOrder order) {
        boolean amountOk = true;
        Long kobo = null;
        try {
            kobo = Kobo.fromNaira(order.amount());
        } catch (RuntimeException ex) {
            amountOk = false;
        }
        Optional<Projection> current = find(sandboxId, order.orderId());
        PollTransition.Decision decision = PollTransition.project(
                current.map(Projection::state).orElse(null),
                amountOk,
                order.status());
        int version = current.map(Projection::screenVersion).orElse(0);
        if (current.isEmpty() || decision.changed()) {
            version = version + 1;
        }
        ObjectNode raw = json.createObjectNode();
        raw.put("demo", true);
        raw.put("simulated", true);
        raw.put("id", order.orderId());
        raw.put("amount", order.amount());
        raw.put("status", order.status());
        raw.put("buyerRealName", order.buyerRealName());
        raw.put("sellerRealName", order.sellerRealName());
        if (current.isEmpty()) {
            jdbc.sql("""
                    insert into orders (
                        sandbox_id, id, side, token_id, quantity, amount_kobo, currency_id,
                        buyer_real_name, seller_real_name, bybit_status, bybit_created_at,
                        state, state_reason, screen_version, raw, updated_at)
                    values (
                        :sandboxId, :id, :side, :tokenId, :quantity, :kobo, :currencyId,
                        :buyer, :seller, :status, :createdAt,
                        :state, :reason, :version, cast(:raw as jsonb), :updatedAt)
                    """)
                    .param("sandboxId", sandboxId)
                    .param("id", order.orderId())
                    .param("side", order.side())
                    .param("tokenId", order.tokenId())
                    .param("quantity", order.quantity())
                    .param("kobo", kobo, java.sql.Types.BIGINT)
                    .param("currencyId", order.currencyId())
                    .param("buyer", order.buyerRealName())
                    .param("seller", order.sellerRealName())
                    .param("status", order.status())
                    .param("createdAt", SqlTime.offset(order.createDate()))
                    .param("state", decision.state())
                    .param("reason", decision.reason())
                    .param("version", version)
                    .param("raw", raw.toString())
                    .param("updatedAt", SqlTime.offset(Instant.now()))
                    .update();
            return;
        }
        jdbc.sql("""
                update orders
                set amount_kobo = :kobo,
                    bybit_status = :status,
                    state = :state,
                    state_reason = :reason,
                    screen_version = :version,
                    raw = cast(:raw as jsonb),
                    updated_at = :updatedAt
                where sandbox_id = :sandboxId and id = :id
                """)
                .param("kobo", kobo, java.sql.Types.BIGINT)
                .param("status", order.status())
                .param("state", decision.state())
                .param("reason", decision.reason())
                .param("version", version)
                .param("raw", raw.toString())
                .param("sandboxId", sandboxId)
                .param("id", order.orderId())
                .param("updatedAt", SqlTime.offset(Instant.now()))
                .update();
    }

    public List<StateOrder> list(String sandboxId) {
        return jdbc.sql("""
                select id, amount_kobo, buyer_real_name, bybit_status, state, state_reason
                from orders
                where sandbox_id = :sandboxId
                order by id
                """)
                .param("sandboxId", sandboxId)
                .query((rs, row) -> new StateOrder(
                        rs.getString("id"),
                        rs.getObject("amount_kobo") == null ? null : rs.getLong("amount_kobo"),
                        rs.getString("buyer_real_name"),
                        rs.getInt("bybit_status"),
                        rs.getString("state"),
                        rs.getString("state_reason")))
                .list();
    }

    public int count(String sandboxId) {
        Long count = jdbc.sql("select count(*) from orders where sandbox_id = :sandboxId")
                .param("sandboxId", sandboxId)
                .query(Long.class)
                .single();
        return count.intValue();
    }

    public record StateOrder(
            String id,
            Long amountKobo,
            String buyer,
            int bybitStatus,
            String state,
            String reason) {
    }

    public Optional<String> rawAmount(String sandboxId, String orderId) {
        return jdbc.sql("select raw from orders where sandbox_id = :sandboxId and id = :id")
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .query(String.class)
                .optional()
                .map(raw -> {
                    try {
                        JsonNode node = json.readTree(raw);
                        return node.path("amount").asText(null);
                    } catch (Exception ex) {
                        return null;
                    }
                });
    }
}

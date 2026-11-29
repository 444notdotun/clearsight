package dev.clearsight.data.repository;

import dev.clearsight.data.model.PollTransition;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.data.model.MockOrder;
import dev.clearsight.data.SqlTime;
import dev.clearsight.data.model.Kobo;
import dev.clearsight.service.impl.RulesEngine;

@Repository
public class OrderRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final AuditLog audit;

    public OrderRepository(JdbcClient jdbc, ObjectMapper json, AuditLog audit) {
        this.jdbc = jdbc;
        this.json = json;
        this.audit = audit;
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

    @Transactional
    public boolean project(String sandboxId, MockOrder order) {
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
        if (current.isPresent() && !decision.changed()) {
            return false;
        }
        int expectedVersion = current.map(Projection::screenVersion).orElse(0);
        int version = expectedVersion + 1;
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
            auditState(sandboxId, order.orderId(), null, decision);
            return true;
        }
        int updated = jdbc.sql("""
                update orders
                set amount_kobo = :kobo,
                    bybit_status = :status,
                    state = :state,
                    state_reason = :reason,
                    screen_version = :version,
                    raw = cast(:raw as jsonb),
                    updated_at = :updatedAt
                where sandbox_id = :sandboxId and id = :id and screen_version = :expected
                """)
                .param("kobo", kobo, java.sql.Types.BIGINT)
                .param("status", order.status())
                .param("state", decision.state())
                .param("reason", decision.reason())
                .param("version", version)
                .param("raw", raw.toString())
                .param("sandboxId", sandboxId)
                .param("id", order.orderId())
                .param("expected", expectedVersion)
                .param("updatedAt", SqlTime.offset(Instant.now()))
                .update();
        if (updated == 0) {
            return false;
        }
        auditState(sandboxId, order.orderId(), current.get().state(), decision);
        return true;
    }

    private void auditState(String sandboxId, String orderId, String from, PollTransition.Decision decision) {
        ObjectNode data = json.createObjectNode();
        data.put("from", from);
        data.put("to", decision.state());
        data.put("reason", decision.reason());
        audit.append(sandboxId, orderId, "SYSTEM", "STATE", data);
    }

    public List<StateOrder> list(String sandboxId) {
        return jdbc.sql("""
                select id, amount_kobo, buyer_real_name, bybit_status, state, state_reason, name_score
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
                        rs.getString("state_reason"),
                        rs.getObject("name_score") == null ? null : rs.getBigDecimal("name_score")))
                .list();
    }

    public List<Candidate> candidates(String sandboxId) {
        return jdbc.sql("""
                select id, amount_kobo, buyer_real_name, bybit_status, state, bybit_created_at
                from orders
                where sandbox_id = :sandboxId
                  and bybit_status in (10, 20)
                  and state not in ('SAFE', 'RELEASED', 'CLOSED', 'RELEASED_EXTERNALLY')
                """)
                .param("sandboxId", sandboxId)
                .query((rs, row) -> new Candidate(
                        rs.getString("id"),
                        rs.getObject("amount_kobo") == null ? null : rs.getLong("amount_kobo"),
                        rs.getString("buyer_real_name"),
                        rs.getInt("bybit_status"),
                        rs.getString("state"),
                        rs.getTimestamp("bybit_created_at").toInstant()))
                .list();
    }

    public List<String> pollableIds(String sandboxId) {
        return jdbc.sql("""
                select id from orders
                where sandbox_id = :sandboxId
                  and state not in ('RELEASED', 'CLOSED', 'RELEASED_EXTERNALLY')
                """)
                .param("sandboxId", sandboxId)
                .query(String.class)
                .list();
    }

    public void markAmbiguous(String sandboxId, String orderId) {
        jdbc.sql("""
                update orders
                set state = 'REVIEW', state_reason = 'AMBIGUOUS_AMOUNT', screen_version = screen_version + 1,
                    updated_at = :updatedAt
                where sandbox_id = :sandboxId and id = :id
                """)
                .param("updatedAt", SqlTime.offset(Instant.now()))
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .update();
    }

    public void applyVerdict(String sandboxId, String orderId, String outcome, String reason, BigDecimal nameScore) {
        jdbc.sql("""
                update orders
                set state = :state, state_reason = :reason, name_score = :score,
                    screen_version = screen_version + 1, updated_at = :updatedAt
                where sandbox_id = :sandboxId and id = :id
                """)
                .param("state", outcome)
                .param("reason", reason, java.sql.Types.VARCHAR)
                .param("score", nameScore)
                .param("updatedAt", SqlTime.offset(Instant.now()))
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .update();
    }

    public void saveVerdict(String sandboxId, String orderId, UUID creditId, RulesEngine.Verdict verdict) {
        ArrayNode checks = json.createArrayNode();
        for (RulesEngine.Check check : verdict.checks()) {
            ObjectNode node = checks.addObject();
            node.put("rule", check.rule());
            node.put("result", check.result());
            node.put("detail", check.detail());
        }
        jdbc.sql("""
                insert into verdicts (id, sandbox_id, order_id, credit_id, outcome, name_score, checks)
                values (:id, :sandboxId, :orderId, :creditId, :outcome, :score, cast(:checks as jsonb))
                """)
                .param("id", UUID.randomUUID())
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .param("creditId", creditId)
                .param("outcome", verdict.outcome())
                .param("score", BigDecimal.valueOf(verdict.nameThousandths()).movePointLeft(3))
                .param("checks", checks.toString())
                .update();
    }

    public int verdictCount(String sandboxId, String orderId) {
        return jdbc.sql("select count(*) from verdicts where sandbox_id = :sandboxId and order_id = :orderId")
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query(Long.class)
                .single()
                .intValue();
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
            String reason,
            BigDecimal nameScore) {
    }

    public record Candidate(
            String id,
            Long amountKobo,
            String buyer,
            int bybitStatus,
            String state,
            Instant createdAt) {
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

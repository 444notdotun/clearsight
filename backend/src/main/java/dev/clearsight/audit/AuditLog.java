package dev.clearsight.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.jdbc.SqlTime;

@Repository
public class AuditLog {

    private static final String GENESIS = "0".repeat(64);

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public AuditLog(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void append(String sandboxId, String orderId, String actor, String event, ObjectNode data) {
        Long current = jdbc.sql("""
                select coalesce(max(seq), 0) from audit_log
                where sandbox_id = :sandboxId and order_id = :orderId
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query(Long.class)
                .single();
        long seq = current + 1;
        String prev = seq == 1 ? GENESIS : jdbc.sql("""
                select hash from audit_log
                where sandbox_id = :sandboxId and order_id = :orderId and seq = :seq
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .param("seq", current)
                .query(String.class)
                .single();
        String at = Instant.now().toString();
        ObjectNode entry = json.createObjectNode();
        entry.put("actor", actor);
        entry.put("at", at);
        entry.set("data", data);
        entry.put("event", event);
        entry.put("orderId", orderId);
        entry.put("prevHash", prev);
        entry.put("sandboxId", sandboxId);
        entry.put("seq", seq);
        String hash = sha256(prev + canonical(entry));
        jdbc.sql("""
                insert into audit_log (sandbox_id, order_id, seq, at, actor, event, data, prev_hash, hash)
                values (:sandboxId, :orderId, :seq, :at, :actor, :event, cast(:data as jsonb), :prev, :hash)
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .param("seq", seq)
                .param("at", SqlTime.offset(Instant.parse(at)))
                .param("actor", actor)
                .param("event", event)
                .param("data", data.toString())
                .param("prev", prev)
                .param("hash", hash)
                .update();
    }

    public int count(String sandboxId, String orderId, String event) {
        Long count = jdbc.sql("""
                select count(*) from audit_log
                where sandbox_id = :sandboxId and order_id = :orderId and event = :event
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .param("event", event)
                .query(Long.class)
                .single();
        return count.intValue();
    }

    static String canonical(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isObject()) {
            List<String> names = new ArrayList<>();
            node.fieldNames().forEachRemaining(names::add);
            Collections.sort(names);
            StringBuilder builder = new StringBuilder("{");
            for (int i = 0; i < names.size(); i++) {
                if (i > 0) {
                    builder.append(',');
                }
                builder.append('"').append(escape(names.get(i))).append('"').append(':')
                        .append(canonical(node.get(names.get(i))));
            }
            return builder.append('}').toString();
        }
        if (node.isArray()) {
            StringBuilder builder = new StringBuilder("[");
            for (int i = 0; i < node.size(); i++) {
                if (i > 0) {
                    builder.append(',');
                }
                builder.append(canonical(node.get(i)));
            }
            return builder.append(']').toString();
        }
        if (node.isTextual()) {
            return "\"" + escape(node.asText()) + "\"";
        }
        if (node.isBoolean()) {
            return node.booleanValue() ? "true" : "false";
        }
        return node.numberValue().toString();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is not available");
        }
    }
}

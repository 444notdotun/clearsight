package dev.clearsight.data.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.clearsight.data.SqlTime;

@Repository
public class BankCreditRepository {

    private final JdbcClient jdbc;

    public BankCreditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Credit(
            UUID id,
            String sandboxId,
            String reference,
            String sessionId,
            long amountKobo,
            String senderName,
            String narration,
            Instant paidAt,
            String boundOrderId) {
    }

    public Optional<UUID> insert(
            String sandboxId,
            String reference,
            String sessionId,
            long amountKobo,
            String senderName,
            String narration,
            Instant paidAt,
            byte[] rawBody,
            String signatureHeader) {
        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("""
                    insert into bank_credits (
                        id, sandbox_id, reference, session_id, amount_kobo, sender_name, narration,
                        paid_at, raw_body, signature_header)
                    values (
                        :id, :sandboxId, :reference, :sessionId, :amount, :sender, :narration,
                        :paidAt, :raw, :signature)
                    """)
                    .param("id", id)
                    .param("sandboxId", sandboxId)
                    .param("reference", reference)
                    .param("sessionId", sessionId)
                    .param("amount", amountKobo)
                    .param("sender", senderName)
                    .param("narration", narration)
                    .param("paidAt", SqlTime.offset(paidAt))
                    .param("raw", rawBody)
                    .param("signature", signatureHeader)
                    .update();
            return Optional.of(id);
        } catch (DuplicateKeyException ex) {
            return Optional.empty();
        }
    }

    public int count(String sandboxId) {
        Long count = jdbc.sql("select count(*) from bank_credits where sandbox_id = :sandboxId")
                .param("sandboxId", sandboxId)
                .query(Long.class)
                .single();
        return count.intValue();
    }

    public boolean markProcessed(UUID id) {
        return jdbc.sql("""
                update bank_credits set processed_at = now()
                where id = :id and processed_at is null
                """)
                .param("id", id)
                .update() == 1;
    }

    public Optional<Credit> find(UUID id) {
        return jdbc.sql("""
                select id, sandbox_id, reference, session_id, amount_kobo, sender_name, narration, paid_at, bound_order_id
                from bank_credits where id = :id
                """)
                .param("id", id)
                .query((rs, row) -> new Credit(
                        rs.getObject("id", UUID.class),
                        rs.getString("sandbox_id"),
                        rs.getString("reference"),
                        rs.getString("session_id"),
                        rs.getLong("amount_kobo"),
                        rs.getString("sender_name"),
                        rs.getString("narration"),
                        rs.getTimestamp("paid_at").toInstant(),
                        rs.getString("bound_order_id")))
                .optional();
    }

    public Optional<Credit> findByReference(String sandboxId, String reference) {
        return jdbc.sql("""
                select id, sandbox_id, reference, session_id, amount_kobo, sender_name, narration, paid_at, bound_order_id
                from bank_credits where sandbox_id = :sandboxId and reference = :reference
                """)
                .param("sandboxId", sandboxId)
                .param("reference", reference)
                .query((rs, row) -> new Credit(
                        rs.getObject("id", UUID.class),
                        rs.getString("sandbox_id"),
                        rs.getString("reference"),
                        rs.getString("session_id"),
                        rs.getLong("amount_kobo"),
                        rs.getString("sender_name"),
                        rs.getString("narration"),
                        rs.getTimestamp("paid_at").toInstant(),
                        rs.getString("bound_order_id")))
                .optional();
    }

    public boolean reused(String sandboxId, UUID currentId, String reference, String sessionId) {
        Long count = jdbc.sql("""
                select count(*) from bank_credits
                where sandbox_id = :sandboxId
                  and id <> :currentId
                  and (reference = :reference or (session_id is not null and session_id = :sessionId))
                """)
                .param("sandboxId", sandboxId)
                .param("currentId", currentId)
                .param("reference", reference)
                .param("sessionId", sessionId)
                .query(Long.class)
                .single();
        return count > 0;
    }

    public void bind(UUID id, String orderId) {
        jdbc.sql("update bank_credits set bound_order_id = :orderId where id = :id")
                .param("orderId", orderId)
                .param("id", id)
                .update();
    }

    public List<Credit> unbound(String sandboxId) {
        return jdbc.sql("""
                select id, sandbox_id, reference, session_id, amount_kobo, sender_name, narration, paid_at, bound_order_id
                from bank_credits
                where sandbox_id = :sandboxId and bound_order_id is null
                order by created_at
                """)
                .param("sandboxId", sandboxId)
                .query((rs, row) -> new Credit(
                        rs.getObject("id", UUID.class),
                        rs.getString("sandbox_id"),
                        rs.getString("reference"),
                        rs.getString("session_id"),
                        rs.getLong("amount_kobo"),
                        rs.getString("sender_name"),
                        rs.getString("narration"),
                        rs.getTimestamp("paid_at").toInstant(),
                        rs.getString("bound_order_id")))
                .list();
    }

    public int count() {
        return jdbc.sql("select count(*) from bank_credits").query(Long.class).single().intValue();
    }

    public byte[] rawBody(String sandboxId, String reference) {
        return jdbc.sql("select raw_body from bank_credits where sandbox_id = :sandboxId and reference = :reference")
                .param("sandboxId", sandboxId)
                .param("reference", reference)
                .query(byte[].class)
                .single();
    }

    public String signatureHeader(String sandboxId, String reference) {
        return jdbc.sql("select signature_header from bank_credits where sandbox_id = :sandboxId and reference = :reference")
                .param("sandboxId", sandboxId)
                .param("reference", reference)
                .query(String.class)
                .single();
    }
}

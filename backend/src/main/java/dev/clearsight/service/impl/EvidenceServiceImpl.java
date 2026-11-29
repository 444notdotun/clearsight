package dev.clearsight.service.impl;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.data.model.Kobo;
import dev.clearsight.data.model.PollTransition;
import dev.clearsight.exception.NotReleasedException;
import dev.clearsight.exception.SandboxNotFoundException;
import dev.clearsight.dto.response.EvidenceDownload;
import dev.clearsight.exception.ValidationFailedException;
import dev.clearsight.service.EvidenceService;
import dev.clearsight.service.SandboxAccessService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class EvidenceServiceImpl implements EvidenceService {

    private static final Logger log = LoggerFactory.getLogger(EvidenceServiceImpl.class);
    private static final DateTimeFormatter WAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'WAT'")
            .withZone(ZoneId.of("Africa/Lagos"));
    private static final List<String> FILES = List.of(
            "order.json", "bank_credit.json", "verdict.json", "check_log.jsonl", "statement.txt", "evidence.pdf");

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final AuditLog audit;
    private final SandboxAccessService access;

    public EvidenceServiceImpl(JdbcClient jdbc, ObjectMapper json, AuditLog audit, SandboxAccessService access) {
        this.jdbc = jdbc;
        this.json = json;
        this.audit = audit;
        this.access = access;
    }

    @Override
    public EvidenceDownload download(HttpServletRequest request, String sandboxId, String orderId) {
        access.require(request, sandboxId);
        String filename = "evidence-" + orderId.substring(orderId.length() - 4) + ".zip";
        return new EvidenceDownload(zip(sandboxId, orderId), filename);
    }

    public byte[] zip(String sandboxId, String orderId) {
        Optional<byte[]> stored = jdbc.sql("""
                select zip from evidence_packs where sandbox_id = :sandboxId and order_id = :orderId
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query(byte[].class)
                .optional();
        if (stored.isPresent()) {
            return stored.get();
        }
        String state = jdbc.sql("select state from orders where sandbox_id = :sandboxId and id = :orderId")
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query(String.class)
                .optional()
                .orElseThrow(SandboxNotFoundException::new);
        if (!PollTransition.RELEASED.equals(state)) {
            throw new NotReleasedException();
        }
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                Built built = build(sandboxId, orderId);
                jdbc.sql("""
                        insert into evidence_packs (sandbox_id, order_id, zip, manifest)
                        values (:sandboxId, :orderId, :zip, :manifest)
                        on conflict (sandbox_id, order_id) do nothing
                        """)
                        .param("sandboxId", sandboxId)
                        .param("orderId", orderId)
                        .param("zip", built.zip())
                        .param("manifest", built.manifest())
                        .update();
                ObjectNode data = json.createObjectNode();
                data.put("demo", true);
                data.put("bytes", built.zip().length);
                audit.append(sandboxId, orderId, "SYSTEM", "EVIDENCE", data);
                log.info("evidence built sandbox={} order={} bytes={}", sandboxId, orderId, built.zip().length);
                return built.zip();
            } catch (RuntimeException ex) {
                last = ex;
                log.warn("evidence build failed sandbox={} order={} attempt={}", sandboxId, orderId, attempt);
            }
        }
        throw last == null ? new IllegalStateException("evidence build failed") : last;
    }

    private Built build(String sandboxId, String orderId) throws RuntimeException {
        OrderRow order = jdbc.sql("""
                select id, state, amount_kobo, buyer_real_name, bybit_status, name_score
                from orders where sandbox_id = :sandboxId and id = :id
                """)
                .param("sandboxId", sandboxId)
                .param("id", orderId)
                .query((rs, row) -> new OrderRow(
                        rs.getString("id"),
                        rs.getString("state"),
                        rs.getObject("amount_kobo") == null ? null : rs.getLong("amount_kobo"),
                        rs.getString("buyer_real_name"),
                        rs.getInt("bybit_status"),
                        rs.getBigDecimal("name_score")))
                .optional()
                .orElseThrow(SandboxNotFoundException::new);
        CreditRow credit = jdbc.sql("""
                select reference, sender_name, amount_kobo, paid_at, raw_body, signature_header
                from bank_credits
                where sandbox_id = :sandboxId and bound_order_id = :orderId
                order by created_at desc
                limit 1
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query((rs, row) -> new CreditRow(
                        rs.getString("reference"),
                        rs.getString("sender_name"),
                        rs.getLong("amount_kobo"),
                        rs.getTimestamp("paid_at").toInstant(),
                        rs.getBytes("raw_body"),
                        rs.getString("signature_header")))
                .optional()
                .orElseThrow(() -> new ValidationFailedException("bankCredit"));
        Optional<VerdictRow> verdict = jdbc.sql("""
                select outcome, name_score, checks::text as checks
                from verdicts
                where sandbox_id = :sandboxId and order_id = :orderId
                order by created_at desc
                limit 1
                """)
                .param("sandboxId", sandboxId)
                .param("orderId", orderId)
                .query((rs, row) -> new VerdictRow(rs.getString("outcome"), rs.getBigDecimal("name_score"), rs.getString("checks")))
                .optional();
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("order.json", orderJson(order, credit));
        files.put("bank_credit.json", credit.rawBody());
        files.put("verdict.json", verdictJson(order, credit, verdict.orElse(null)));
        files.put("check_log.jsonl", checkLog(order, verdict.orElse(null)));
        String prose = statement(order, credit);
        files.put("statement.txt", prose.getBytes(StandardCharsets.UTF_8));
        files.put("evidence.pdf", EvidencePdf.onePage(pdfLines(prose)));
        String manifest = manifest(files);
        return new Built(zip(files, manifest), manifest);
    }

    private byte[] orderJson(OrderRow order, CreditRow credit) {
        ObjectNode node = json.createObjectNode();
        node.put("demo", true);
        node.put("simulated", true);
        node.put("orderId", order.id());
        node.put("state", order.state());
        node.put("bybitStatus", order.bybitStatus());
        node.put("amountNgn", order.amountKobo() == null ? null : "NGN " + Kobo.formatNgn(order.amountKobo()));
        node.put("buyer", order.buyer());
        node.put("accountMasked", "****0902");
        node.put("bankReference", credit.reference());
        node.put("signatureHeader", credit.signature());
        return write(node);
    }

    private byte[] verdictJson(OrderRow order, CreditRow credit, VerdictRow verdict) {
        ObjectNode node = json.createObjectNode();
        node.put("demo", true);
        node.put("orderId", order.id());
        node.put("signatureHeader", credit.signature());
        if (verdict == null) {
            node.put("outcome", "SEEDED");
            node.putNull("nameScore");
            node.putArray("checks");
        } else {
            node.put("outcome", verdict.outcome());
            if (verdict.score() == null) {
                node.putNull("nameScore");
            } else {
                node.put("nameScore", verdict.score());
            }
            try {
                node.set("checks", json.readTree(verdict.checks()));
            } catch (Exception ex) {
                node.putArray("checks");
            }
        }
        return write(node);
    }

    private byte[] checkLog(OrderRow order, VerdictRow verdict) {
        StringBuilder lines = new StringBuilder();
        if (verdict == null) {
            lines.append(line(Map.of("demo", true, "orderId", order.id(), "event", "SEEDED")));
        } else {
            try {
                for (var check : json.readTree(verdict.checks())) {
                    ObjectNode row = json.createObjectNode();
                    row.put("demo", true);
                    row.put("orderId", order.id());
                    row.set("check", check);
                    lines.append(row.toString()).append('\n');
                }
            } catch (Exception ex) {
                lines.append(line(Map.of("demo", true, "orderId", order.id(), "event", "VERDICT")));
            }
            if (lines.isEmpty()) {
                lines.append(line(Map.of("demo", true, "orderId", order.id(), "outcome", verdict.outcome())));
            }
        }
        return lines.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String statement(OrderRow order, CreditRow credit) {
        String amount = order.amountKobo() == null ? "NGN --" : "NGN " + Kobo.formatNgn(order.amountKobo());
        String paid = "NGN " + Kobo.formatNgn(credit.amountKobo());
        return """
                DEMO
                Simulated evidence pack. Not legal advice.
                Clearsight never holds funds.

                Order %s
                State %s
                Order amount %s
                Bank credit %s
                Buyer %s
                Paid by %s
                Paid at %s
                Bank reference %s
                Receiving account ****0902

                This record describes a simulated payment. It does not move money.
                """.formatted(
                last4(order.id()),
                order.state(),
                amount,
                paid,
                order.buyer(),
                credit.sender(),
                WAT.format(credit.paidAt()),
                credit.reference());
    }

    private static List<String> pdfLines(String statement) {
        List<String> lines = new ArrayList<>();
        for (String line : statement.split("\n")) {
            lines.add(line);
        }
        return lines;
    }

    private String manifest(Map<String, byte[]> files) {
        StringBuilder manifest = new StringBuilder();
        for (String name : FILES) {
            manifest.append(sha256(files.get(name))).append("  ").append(name).append('\n');
        }
        return manifest.toString();
    }

    private byte[] zip(Map<String, byte[]> files, String manifest) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
                for (String name : FILES) {
                    zip.putNextEntry(new ZipEntry(name));
                    zip.write(files.get(name));
                    zip.closeEntry();
                }
                zip.putNextEntry(new ZipEntry("manifest.sha256"));
                zip.write(manifest.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            return buffer.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("evidence zip failed");
        }
    }

    private byte[] write(ObjectNode node) {
        try {
            return json.writeValueAsBytes(node);
        } catch (Exception ex) {
            throw new IllegalStateException("evidence json failed");
        }
    }

    private String line(Map<String, Object> values) {
        try {
            return json.writeValueAsString(values) + "\n";
        } catch (Exception ex) {
            throw new IllegalStateException("evidence log failed");
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is not available");
        }
    }

    private static String last4(String orderId) {
        return orderId.substring(orderId.length() - 4);
    }

    private record Built(byte[] zip, String manifest) {
    }

    private record OrderRow(String id, String state, Long amountKobo, String buyer, int bybitStatus, java.math.BigDecimal score) {
    }

    private record CreditRow(String reference, String sender, long amountKobo, Instant paidAt, byte[] rawBody, String signature) {
    }

    private record VerdictRow(String outcome, java.math.BigDecimal score, String checks) {
    }
}

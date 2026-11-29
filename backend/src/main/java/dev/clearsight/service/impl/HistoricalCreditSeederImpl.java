package dev.clearsight.service.impl;

import dev.clearsight.data.repository.BankCreditRepository;
import dev.clearsight.crypto.WebhookSignatures;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.data.model.DemoFixtures;
import dev.clearsight.service.HistoricalCreditService;

@Component
public class HistoricalCreditSeederImpl implements HistoricalCreditService {

    private final BankCreditRepository credits;
    private final AuditLog audit;
    private final ObjectMapper json;
    private final String secret;
    private final String keyId;

    public HistoricalCreditSeederImpl(
            BankCreditRepository credits,
            AuditLog audit,
            ObjectMapper json,
            @Value("${BANK_WEBHOOK_SIGNING_SECRET}") String secret,
            @Value("${BANK_WEBHOOK_KEY_ID:whk_demo1}") String keyId) {
        this.credits = credits;
        this.audit = audit;
        this.json = json;
        this.secret = secret;
        this.keyId = keyId;
    }

    public void seed(String sandboxId) {
        byte[] body = payload(sandboxId);
        long signedAt = DemoFixtures.ORDER_4790_PAID_AT.getEpochSecond();
        String header = WebhookSignatures.sign(secret, keyId, signedAt, body);
        credits.insert(
                sandboxId,
                DemoFixtures.ORDER_4790_REFERENCE,
                DemoFixtures.ORDER_4790_SESSION,
                12_400_000L,
                "FOLASADE TEMITOPE ADEYEMI",
                "DEMO seed",
                DemoFixtures.ORDER_4790_PAID_AT,
                body,
                header);
        credits.findByReference(sandboxId, DemoFixtures.ORDER_4790_REFERENCE)
                .ifPresent(credit -> credits.bind(credit.id(), DemoFixtures.ORDER_4790));
        ObjectNode data = json.createObjectNode();
        data.put("seeded", true);
        data.put("reference", DemoFixtures.ORDER_4790_REFERENCE);
        data.put("demo", true);
        audit.append(sandboxId, DemoFixtures.ORDER_4790, "SYSTEM", "SEEDED", data);
    }

    private byte[] payload(String sandboxId) {
        Map<String, Object> authorization = new LinkedHashMap<>();
        authorization.put("sender_bank", "Demo Bank A (simulated)");
        authorization.put("sender_bank_account_number", "XXXXXX0011");
        authorization.put("sender_name", "FOLASADE TEMITOPE ADEYEMI");
        authorization.put("narration", "DEMO seed");
        authorization.put("receiver_bank_account_number", "XXXXXX0902");
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("simulated", true);
        metadata.put("demo", true);
        metadata.put("sandbox_id", sandboxId);
        metadata.put("session_id", DemoFixtures.ORDER_4790_SESSION);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", 900790);
        data.put("domain", "test");
        data.put("status", "success");
        data.put("reference", DemoFixtures.ORDER_4790_REFERENCE);
        data.put("amount", 12_400_000);
        data.put("currency", "NGN");
        data.put("paid_at", DemoFixtures.ORDER_4790_PAID_AT.toString());
        data.put("channel", "dedicated_nuban");
        data.put("authorization", authorization);
        data.put("metadata", metadata);
        try {
            return json.writeValueAsBytes(Map.of("event", "charge.success", "data", data));
        } catch (Exception ex) {
            throw new IllegalStateException("seed payload failed");
        }
    }

    public Instant signedAt() {
        return DemoFixtures.ORDER_4790_PAID_AT;
    }
}

package dev.clearsight.bank;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.api.ApiException;
import dev.clearsight.sandbox.SandboxRepository;

@Service
public class BankWebhookService {

    private static final Logger log = LoggerFactory.getLogger(BankWebhookService.class);
    static final int MAX_BYTES = 64 * 1024;

    private final BankCreditRepository credits;
    private final SandboxRepository sandboxes;
    private final CreditBinder binder;
    private final Executor rulesExecutor;
    private final ObjectMapper json;
    private final Clock clock;
    private final String secret;
    private final String keyId;

    public BankWebhookService(
            BankCreditRepository credits,
            SandboxRepository sandboxes,
            CreditBinder binder,
            @Qualifier("rulesExecutor") Executor rulesExecutor,
            ObjectMapper json,
            Clock clock,
            @Value("${BANK_WEBHOOK_SIGNING_SECRET}") String secret,
            @Value("${BANK_WEBHOOK_KEY_ID:whk_demo1}") String keyId) {
        this.credits = credits;
        this.sandboxes = sandboxes;
        this.binder = binder;
        this.rulesExecutor = rulesExecutor;
        this.json = json;
        this.clock = clock;
        this.secret = secret;
        this.keyId = keyId;
    }

    public Map<String, Object> receive(String header, byte[] body, long startedNanos) {
        if (body.length > MAX_BYTES) {
            throw ApiException.payloadTooLarge();
        }
        if (!WebhookSignatures.verify(secret, keyId, header, body, clock.instant(), true)) {
            throw ApiException.badSignature();
        }
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (Exception ex) {
            throw ApiException.unroutable("body");
        }
        JsonNode data = root.path("data");
        String reference = text(data, "reference");
        String sandboxId = text(data.path("metadata"), "sandbox_id");
        if (reference == null || sandboxId == null || sandboxes.findById(sandboxId).isEmpty()) {
            throw ApiException.unroutable(reference == null ? "reference" : "sandbox_id");
        }
        if (credits.findByReference(sandboxId, reference).isPresent()) {
            log.info("webhook duplicate reference={}", reference);
            return Map.of("duplicate", true);
        }
        if (credits.count(sandboxId) >= 100) {
            throw ApiException.limitReached("At most 100 bank credits in a sandbox.");
        }
        String sessionId = text(data.path("metadata"), "session_id");
        long amount = data.path("amount").asLong();
        String sender = text(data.path("authorization"), "sender_name");
        String narration = text(data.path("authorization"), "narration");
        Instant paidAt = Instant.parse(text(data, "paid_at"));
        var inserted = credits.insert(sandboxId, reference, sessionId, amount, sender, narration == null ? "" : narration,
                paidAt, body, header);
        if (inserted.isEmpty()) {
            log.info("webhook duplicate reference={}", reference);
            return Map.of("duplicate", true);
        }
        UUID creditId = inserted.get();
        rulesExecutor.execute(() -> binder.bind(creditId));
        long elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000;
        log.info("webhook accepted sandbox={} elapsedMs={}", sandboxId, elapsedMs);
        return Map.of("received", true);
    }

    public boolean reverify(byte[] rawBody, String header) {
        return WebhookSignatures.verify(secret, keyId, header, rawBody, clock.instant(), false);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            return null;
        }
        return value.asText();
    }

    public String secretForTests() {
        return secret;
    }

    public String keyForTests() {
        return keyId;
    }

    static byte[] unsigned(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}

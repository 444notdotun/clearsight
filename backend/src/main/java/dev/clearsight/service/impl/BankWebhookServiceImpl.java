package dev.clearsight.service.impl;

import dev.clearsight.data.repository.BankCreditRepository;
import dev.clearsight.crypto.WebhookSignatures;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.dto.response.BankWebhookResponse;
import dev.clearsight.service.BankWebhookService;
import dev.clearsight.service.CreditBindingService;
import dev.clearsight.service.SandboxAccessService;
import jakarta.servlet.http.HttpServletRequest;

import dev.clearsight.data.repository.SandboxRepository;
import dev.clearsight.exception.BadSignatureException;
import dev.clearsight.exception.LimitReachedException;
import dev.clearsight.exception.PayloadTooLargeException;
import dev.clearsight.exception.UnroutableException;

@Service
public class BankWebhookServiceImpl implements BankWebhookService {

    private static final Logger log = LoggerFactory.getLogger(BankWebhookServiceImpl.class);
    public static final int MAX_BYTES = 64 * 1024;

    private final BankCreditRepository credits;
    private final SandboxRepository sandboxes;
    private final CreditBindingService binder;
    private final Executor rulesExecutor;
    private final ObjectMapper json;
    private final Clock clock;
    private final String secret;
    private final String keyId;
    private final SandboxAccessService access;
    private final SandboxRateLimiter limiter;

    public BankWebhookServiceImpl(
            BankCreditRepository credits,
            SandboxRepository sandboxes,
            CreditBindingService binder,
            @Qualifier("rulesExecutor") Executor rulesExecutor,
            ObjectMapper json,
            Clock clock,
            @Value("${BANK_WEBHOOK_SIGNING_SECRET}") String secret,
            @Value("${BANK_WEBHOOK_KEY_ID:whk_demo1}") String keyId,
            SandboxAccessService access,
            SandboxRateLimiter limiter) {
        this.credits = credits;
        this.sandboxes = sandboxes;
        this.binder = binder;
        this.rulesExecutor = rulesExecutor;
        this.json = json;
        this.clock = clock;
        this.secret = secret;
        this.keyId = keyId;
        this.access = access;
        this.limiter = limiter;
    }

    @Override
    public BankWebhookResponse receive(HttpServletRequest request) {
        rejectRemoteFlood(request);
        long started = System.nanoTime();
        int length = request.getContentLength();
        if (length > MAX_BYTES) {
            throw new PayloadTooLargeException();
        }
        byte[] body;
        try {
            body = request.getInputStream().readAllBytes();
        } catch (java.io.IOException ex) {
            throw new UnroutableException("body");
        }
        return receive(request.getHeader("Paystack-Signature"), body, started);
    }

    private void rejectRemoteFlood(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (remote == null || "127.0.0.1".equals(remote) || "::1".equals(remote) || "0:0:0:0:0:0:0:1".equals(remote)) {
            return;
        }
        limiter.tryAcquire("webhook:" + access.hashIp(remote), clock.instant(), 60, Duration.ofMinutes(1))
                .ifPresent(retry -> {
                    throw new dev.clearsight.exception.RateLimitedException(retry);
                });
    }

    public BankWebhookResponse receive(String header, byte[] body, long startedNanos) {
        if (body.length > MAX_BYTES) {
            throw new PayloadTooLargeException();
        }
        if (!WebhookSignatures.verify(secret, keyId, header, body, clock.instant(), true)) {
            throw new BadSignatureException();
        }
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (java.io.IOException ex) {
            throw new UnroutableException("body");
        }
        JsonNode data = root.path("data");
        String reference = text(data, "reference");
        String sandboxId = text(data.path("metadata"), "sandbox_id");
        if (reference == null || sandboxId == null || sandboxes.findById(sandboxId).isEmpty()) {
            throw new UnroutableException(reference == null ? "reference" : "sandbox_id");
        }
        if (credits.findByReference(sandboxId, reference).isPresent()) {
            log.info("webhook duplicate reference={}", reference);
            return new BankWebhookResponse(null, true);
        }
        if (credits.count(sandboxId) >= 100) {
            throw new LimitReachedException("At most 100 bank credits in a sandbox.");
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
            return new BankWebhookResponse(null, true);
        }
        UUID creditId = inserted.get();
        rulesExecutor.execute(() -> binder.bind(creditId));
        long elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000;
        log.info("webhook accepted sandbox={} elapsedMs={}", sandboxId, elapsedMs);
        return new BankWebhookResponse(true, null);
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

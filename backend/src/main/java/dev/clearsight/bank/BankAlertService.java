package dev.clearsight.bank;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.api.ApiException;

@Service
public class BankAlertService {

    private final BankCreditRepository credits;
    private final BankWebhookService signatures;
    private final ObjectMapper json;
    private final Clock clock;
    private final WebServerApplicationContext server;
    private final String configuredBaseUrl;
    private final String keyId;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final SecureRandom random = new SecureRandom();

    public BankAlertService(
            BankCreditRepository credits,
            BankWebhookService signatures,
            ObjectMapper json,
            Clock clock,
            WebServerApplicationContext server,
            @Value("${SELF_BASE_URL:}") String configuredBaseUrl,
            @Value("${BANK_WEBHOOK_KEY_ID:whk_demo1}") String keyId) {
        this.credits = credits;
        this.signatures = signatures;
        this.json = json;
        this.clock = clock;
        this.server = server;
        this.configuredBaseUrl = configuredBaseUrl;
        this.keyId = keyId;
    }

    public Map<String, Object> send(String sandboxId, String senderName, Long amountKobo, String narration, String resendOf) {
        String reference = "SIM_" + randomToken();
        String sessionId;
        Instant paidAt;
        long amount;
        String sender;
        String memo;
        if (resendOf != null && !resendOf.isBlank()) {
            BankCreditRepository.Credit original = credits.findByReference(sandboxId, resendOf)
                    .orElseThrow(() -> ApiException.validation("resendOfReference"));
            sessionId = original.sessionId();
            paidAt = original.paidAt();
            amount = original.amountKobo();
            sender = original.senderName();
            memo = original.narration();
        } else {
            validateSender(senderName);
            if (amountKobo == null || amountKobo <= 0) {
                throw ApiException.validation("amountKobo");
            }
            sessionId = "10000426" + Math.abs(random.nextInt());
            paidAt = clock.instant();
            amount = amountKobo;
            sender = senderName;
            memo = narration == null ? "DEMO payment" : narration;
        }
        byte[] body = payload(sandboxId, reference, sessionId, amount, sender, memo, paidAt);
        String header = WebhookSignatures.sign(signatures.secretForTests(), keyId, clock.instant().getEpochSecond(), body);
        int status = post(body, header);
        return Map.of("reference", reference, "webhookStatus", status);
    }

    private int post(byte[] body, String header) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + "/webhooks/bank"))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header("Paystack-Signature", header)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            return http.send(request, HttpResponse.BodyHandlers.ofByteArray()).statusCode();
        } catch (Exception ex) {
            throw new IllegalStateException("bank webhook call failed");
        }
    }

    private byte[] payload(
            String sandboxId, String reference, String sessionId, long amount, String sender, String narration, Instant paidAt) {
        Map<String, Object> authorization = new LinkedHashMap<>();
        authorization.put("sender_bank", "Demo Bank A (simulated)");
        authorization.put("sender_bank_account_number", "XXXXXX0011");
        authorization.put("sender_name", sender);
        authorization.put("narration", narration);
        authorization.put("receiver_bank_account_number", "XXXXXX0902");
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("simulated", true);
        metadata.put("demo", true);
        metadata.put("sandbox_id", sandboxId);
        metadata.put("session_id", sessionId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", 900001);
        data.put("domain", "test");
        data.put("status", "success");
        data.put("reference", reference);
        data.put("amount", amount);
        data.put("currency", "NGN");
        data.put("paid_at", paidAt.toString());
        data.put("channel", "dedicated_nuban");
        data.put("authorization", authorization);
        data.put("metadata", metadata);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("event", "charge.success");
        root.put("data", data);
        try {
            return json.writeValueAsBytes(root);
        } catch (Exception ex) {
            throw new IllegalStateException("bank payload failed");
        }
    }

    private String baseUrl() {
        if (configuredBaseUrl != null && !configuredBaseUrl.isBlank()) {
            return configuredBaseUrl.endsWith("/")
                    ? configuredBaseUrl.substring(0, configuredBaseUrl.length() - 1)
                    : configuredBaseUrl;
        }
        return "http://127.0.0.1:" + server.getWebServer().getPort();
    }

    private String randomToken() {
        byte[] bytes = new byte[9];
        random.nextBytes(bytes);
        return java.util.HexFormat.of().formatHex(bytes);
    }

    static void validateSender(String senderName) {
        if (senderName == null || senderName.isBlank() || senderName.length() > 80 || senderName.chars()
                .anyMatch(ch -> ch == '<' || ch == '>' || Character.isDigit(ch))) {
            throw ApiException.validation("senderName");
        }
    }
}

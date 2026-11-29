package dev.clearsight.service.impl;

import dev.clearsight.data.repository.BankCreditRepository;
import dev.clearsight.crypto.WebhookSignatures;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.clearsight.client.BankWebhookClient;
import dev.clearsight.dto.request.SendBankCreditRequest;
import dev.clearsight.dto.response.SendBankCreditResponse;
import dev.clearsight.exception.ValidationFailedException;
import dev.clearsight.service.BankAlertService;
import dev.clearsight.service.SandboxAccessService;
import jakarta.servlet.http.HttpServletRequest;


@Service
public class BankAlertServiceImpl implements BankAlertService {

    private final BankCreditRepository credits;
    private final BankWebhookClient client;
    private final SandboxAccessService access;
    private final ObjectMapper json;
    private final Clock clock;
    private final String secret;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();

    public BankAlertServiceImpl(
            BankCreditRepository credits,
            BankWebhookClient client,
            SandboxAccessService access,
            ObjectMapper json,
            Clock clock,
            @Value("${BANK_WEBHOOK_SIGNING_SECRET}") String secret,
            @Value("${BANK_WEBHOOK_KEY_ID:whk_demo1}") String keyId) {
        this.credits = credits;
        this.client = client;
        this.access = access;
        this.json = json;
        this.clock = clock;
        this.secret = secret;
        this.keyId = keyId;
    }

    @Override
    public SendBankCreditResponse send(HttpServletRequest request, String sandboxId, SendBankCreditRequest body) {
        access.require(request, sandboxId);
        return send(sandboxId, body.senderName(), body.amountKobo(), body.narration(), body.resendOfReference());
    }

    @Override
    public SendBankCreditResponse send(String sandboxId, String senderName, Long amountKobo, String narration, String resendOf) {
        String reference = "SIM_" + randomToken();
        String sessionId;
        Instant paidAt;
        long amount;
        String sender;
        String memo;
        if (resendOf != null && !resendOf.isBlank()) {
            BankCreditRepository.Credit original = credits.findByReference(sandboxId, resendOf)
                    .orElseThrow(() -> new ValidationFailedException("resendOfReference"));
            sessionId = original.sessionId();
            paidAt = original.paidAt();
            amount = original.amountKobo();
            sender = original.senderName();
            memo = original.narration();
        } else {
            validateSender(senderName);
            if (amountKobo == null || amountKobo <= 0) {
                throw new ValidationFailedException("amountKobo");
            }
            sessionId = "10000426" + Math.abs(random.nextInt());
            paidAt = clock.instant();
            amount = amountKobo;
            sender = senderName;
            memo = narration == null ? "DEMO payment" : narration;
        }
        byte[] body = payload(sandboxId, reference, sessionId, amount, sender, memo, paidAt);
        String header = WebhookSignatures.sign(secret, keyId, clock.instant().getEpochSecond(), body);
        int status = client.post(body, header);
        return new SendBankCreditResponse(reference, status);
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
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("bank payload failed");
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[9];
        random.nextBytes(bytes);
        return java.util.HexFormat.of().formatHex(bytes);
    }

    static void validateSender(String senderName) {
        if (senderName == null || senderName.isBlank() || senderName.length() > 80 || senderName.chars()
                .anyMatch(ch -> ch == '<' || ch == '>' || Character.isDigit(ch))) {
            throw new ValidationFailedException("senderName");
        }
    }
}

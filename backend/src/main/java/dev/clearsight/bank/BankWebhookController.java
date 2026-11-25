package dev.clearsight.bank;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.api.ApiException;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class BankWebhookController {

    private final BankWebhookService webhooks;

    public BankWebhookController(BankWebhookService webhooks) {
        this.webhooks = webhooks;
    }

    @PostMapping("/webhooks/bank")
    public ResponseEntity<Map<String, Object>> receive(HttpServletRequest request) throws java.io.IOException {
        long started = System.nanoTime();
        int length = request.getContentLength();
        if (length > BankWebhookService.MAX_BYTES) {
            throw ApiException.payloadTooLarge();
        }
        byte[] body = request.getInputStream().readAllBytes();
        String header = request.getHeader("Paystack-Signature");
        return ResponseEntity.ok(webhooks.receive(header, body, started));
    }
}

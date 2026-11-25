package dev.clearsight.bank;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.api.ApiException;
import dev.clearsight.sandbox.SandboxRateLimiter;
import dev.clearsight.sandbox.SandboxService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class BankWebhookController {

    private final BankWebhookService webhooks;
    private final SandboxRateLimiter limiter;
    private final SandboxService sandboxes;
    private final Clock clock;

    public BankWebhookController(
            BankWebhookService webhooks, SandboxRateLimiter limiter, SandboxService sandboxes, Clock clock) {
        this.webhooks = webhooks;
        this.limiter = limiter;
        this.sandboxes = sandboxes;
        this.clock = clock;
    }

    @PostMapping("/webhooks/bank")
    public ResponseEntity<Map<String, Object>> receive(HttpServletRequest request) throws java.io.IOException {
        String remote = request.getRemoteAddr();
        if (remote != null && !"127.0.0.1".equals(remote) && !"::1".equals(remote) && !"0:0:0:0:0:0:0:1".equals(remote)) {
            limiter.tryAcquire("webhook:" + sandboxes.hashIp(remote), clock.instant(), 60, Duration.ofMinutes(1))
                    .ifPresent(retry -> {
                        throw ApiException.rateLimited(retry);
                    });
        }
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

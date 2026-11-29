package dev.clearsight.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.response.BankWebhookResponse;
import dev.clearsight.service.BankWebhookService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class BankWebhookController {

    private final BankWebhookService webhooks;

    public BankWebhookController(BankWebhookService webhooks) {
        this.webhooks = webhooks;
    }

    @PostMapping("/webhooks/bank")
    public ResponseEntity<BankWebhookResponse> receive(HttpServletRequest request) {
        return ResponseEntity.ok(webhooks.receive(request));
    }
}

package dev.clearsight.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.response.AuditResponse;
import dev.clearsight.service.AuditQueryService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class AuditController {

    private final AuditQueryService audits;

    public AuditController(AuditQueryService audits) {
        this.audits = audits;
    }

    @GetMapping("/api/v1/sandboxes/{id}/orders/{orderId}/audit")
    public ResponseEntity<AuditResponse> audit(
            HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        return ResponseEntity.ok(audits.audit(request, id, orderId));
    }
}

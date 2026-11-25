package dev.clearsight.audit;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.sandbox.SandboxService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class AuditController {

    private final SandboxService sandboxes;
    private final AuditLog audit;
    private final Clock clock;

    public AuditController(SandboxService sandboxes, AuditLog audit, Clock clock) {
        this.sandboxes = sandboxes;
        this.audit = audit;
        this.clock = clock;
    }

    @GetMapping("/api/v1/sandboxes/{id}/orders/{orderId}/audit")
    public Map<String, Object> audit(HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        sandboxes.require(request, id, clock.instant());
        AuditLog.Check check = audit.verify(id, orderId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("valid", check.valid());
        body.put("entries", check.entries());
        if (check.valid()) {
            body.put("headHash", check.headHash());
        } else {
            body.put("firstBadSeq", check.firstBadSeq());
        }
        return body;
    }
}

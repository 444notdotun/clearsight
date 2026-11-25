package dev.clearsight.evidence;

import java.time.Clock;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.sandbox.SandboxService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class EvidenceController {

    private final SandboxService sandboxes;
    private final EvidenceService evidence;
    private final Clock clock;

    public EvidenceController(SandboxService sandboxes, EvidenceService evidence, Clock clock) {
        this.sandboxes = sandboxes;
        this.evidence = evidence;
        this.clock = clock;
    }

    @GetMapping("/api/v1/sandboxes/{id}/orders/{orderId}/evidence.zip")
    public ResponseEntity<byte[]> download(HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        sandboxes.require(request, id, clock.instant());
        byte[] zip = evidence.zip(id, orderId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"evidence-" + orderId.substring(orderId.length() - 4) + ".zip\"")
                .body(zip);
    }
}

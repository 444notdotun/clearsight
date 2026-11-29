package dev.clearsight.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.response.EvidenceDownload;
import dev.clearsight.service.EvidenceService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class EvidenceController {

    private final EvidenceService evidence;

    public EvidenceController(EvidenceService evidence) {
        this.evidence = evidence;
    }

    @GetMapping("/api/v1/sandboxes/{id}/orders/{orderId}/evidence.zip")
    public ResponseEntity<byte[]> download(
            HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        EvidenceDownload file = evidence.download(request, id, orderId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
                .body(file.body());
    }
}

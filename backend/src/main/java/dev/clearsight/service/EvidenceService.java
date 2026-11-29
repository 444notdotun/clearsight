package dev.clearsight.service;

import dev.clearsight.dto.response.EvidenceDownload;
import jakarta.servlet.http.HttpServletRequest;

public interface EvidenceService {
    EvidenceDownload download(HttpServletRequest request, String sandboxId, String orderId);
}

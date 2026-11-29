package dev.clearsight.service;

import dev.clearsight.dto.response.AuditResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface AuditQueryService {
    AuditResponse audit(HttpServletRequest request, String sandboxId, String orderId);
}

package dev.clearsight.service.impl;

import org.springframework.stereotype.Service;

import dev.clearsight.data.repository.AuditLog;
import dev.clearsight.dto.response.AuditResponse;
import dev.clearsight.service.AuditQueryService;
import dev.clearsight.service.SandboxAccessService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class AuditQueryServiceImpl implements AuditQueryService {

    private final SandboxAccessService access;
    private final AuditLog audit;

    public AuditQueryServiceImpl(SandboxAccessService access, AuditLog audit) {
        this.access = access;
        this.audit = audit;
    }

    @Override
    public AuditResponse audit(HttpServletRequest request, String sandboxId, String orderId) {
        access.require(request, sandboxId);
        AuditLog.Check check = audit.verify(sandboxId, orderId);
        if (check.valid()) {
            return new AuditResponse(true, check.entries(), check.headHash(), null);
        }
        return new AuditResponse(false, check.entries(), null, check.firstBadSeq());
    }
}

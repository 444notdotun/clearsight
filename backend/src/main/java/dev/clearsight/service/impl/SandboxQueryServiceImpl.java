package dev.clearsight.service.impl;

import org.springframework.stereotype.Service;

import dev.clearsight.data.repository.BankCreditRepository;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.data.repository.OrderRepository;
import dev.clearsight.dto.response.SandboxStateResponse;
import dev.clearsight.mapping.SandboxStateMapper;
import dev.clearsight.service.SandboxAccessService;
import dev.clearsight.service.SandboxQueryService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class SandboxQueryServiceImpl implements SandboxQueryService {

    private final SandboxAccessService access;
    private final OrderRepository orders;
    private final BankCreditRepository credits;
    private final DeviceSessions sessions;

    public SandboxQueryServiceImpl(
            SandboxAccessService access,
            OrderRepository orders,
            BankCreditRepository credits,
            DeviceSessions sessions) {
        this.access = access;
        this.orders = orders;
        this.credits = credits;
        this.sessions = sessions;
    }

    @Override
    public SandboxStateResponse state(HttpServletRequest request, String sandboxId) {
        var sandbox = access.require(request, sandboxId);
        return SandboxStateMapper.toResponse(
                orders.list(sandboxId),
                credits.unbound(sandboxId),
                sessions.hasLive(sandboxId),
                sandbox.expiresAt());
    }
}

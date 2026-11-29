package dev.clearsight.service.impl;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.clearsight.data.repository.MockBybitRepository;
import dev.clearsight.data.model.MockOrder;
import dev.clearsight.data.repository.SandboxRepository;
import dev.clearsight.dto.request.AddOrderRequest;
import dev.clearsight.exception.LimitReachedException;
import dev.clearsight.exception.ValidationFailedException;
import dev.clearsight.service.SandboxAccessService;
import dev.clearsight.service.SandboxOrderService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class SandboxOrderServiceImpl implements SandboxOrderService {

    private final SandboxAccessService access;
    private final MockBybitRepository mockOrders;
    private final SandboxRepository sandboxes;
    private final Clock clock;

    public SandboxOrderServiceImpl(
            SandboxAccessService access,
            MockBybitRepository mockOrders,
            SandboxRepository sandboxes,
            Clock clock) {
        this.access = access;
        this.mockOrders = mockOrders;
        this.sandboxes = sandboxes;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void add(HttpServletRequest request, String sandboxId, AddOrderRequest body) {
        access.require(request, sandboxId);
        addOrder(sandboxId, body.orderId(), body.buyerRealName(), body.quantity(), body.amount(), clock.instant());
    }

    @Override
    @Transactional
    public void markPaid(HttpServletRequest request, String sandboxId, String orderId) {
        access.require(request, sandboxId);
        markPaid(sandboxId, orderId, clock.instant());
    }

    @Override
    @Transactional
    public void markPaid(String sandboxId, String orderId, Instant now) {
        MockOrder order = mockOrders.find(sandboxId, orderId)
                .orElseThrow(() -> new ValidationFailedException("orderId"));
        markBuyerPaid(sandboxId, orderId, order);
        sandboxes.nudgePoll(sandboxId, now);
    }

    private void addOrder(String sandboxId, String orderId, String buyer, String quantity, String amount, Instant now) {
        rejectDuplicate(sandboxId, orderId);
        rejectOrderCap(sandboxId);
        mockOrders.insertCustom(sandboxId, orderId, buyer, quantity, amount, now);
        sandboxes.nudgePoll(sandboxId, now);
    }

    private void rejectDuplicate(String sandboxId, String orderId) {
        if (mockOrders.find(sandboxId, orderId).isPresent()) {
            throw new ValidationFailedException("orderId");
        }
    }

    private void rejectOrderCap(String sandboxId) {
        if (mockOrders.countOrders(sandboxId) >= 50) {
            throw new LimitReachedException("At most 50 orders in a sandbox.");
        }
    }

    private void markBuyerPaid(String sandboxId, String orderId, MockOrder order) {
        if (order.status() == 10) {
            mockOrders.updateStatus(sandboxId, orderId, 20);
        }
    }
}

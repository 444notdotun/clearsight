package dev.clearsight.service;

import java.time.Instant;

import dev.clearsight.dto.request.AddOrderRequest;
import jakarta.servlet.http.HttpServletRequest;

public interface SandboxOrderService {
    void add(HttpServletRequest request, String sandboxId, AddOrderRequest body);

    void markPaid(HttpServletRequest request, String sandboxId, String orderId);

    void markPaid(String sandboxId, String orderId, Instant now);
}

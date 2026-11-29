package dev.clearsight.service;

import java.time.Instant;

import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.dto.response.ReleaseProbeResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface ReleaseService {
    ReleaseProbeResponse probe(HttpServletRequest request, String sandboxId, String orderId);

    void finish(DeviceSessions.Session session, String orderId, int screenVersion, String mode, Long clientHoldMs, Instant now);
}

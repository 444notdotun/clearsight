package dev.clearsight.service;

import java.util.List;
import java.util.Optional;

import dev.clearsight.data.model.GlassesOrder;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.dto.response.ScreenResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface ScreenService {
    Optional<ScreenResponse> poll(HttpServletRequest request, Integer since);

    ScreenResponse current(DeviceSessions.Session session);

    Optional<GlassesOrder> order(String sandboxId, String orderId);

    List<String> rotation(String sandboxId);

    int screenVersion(String sandboxId, String orderId);
}

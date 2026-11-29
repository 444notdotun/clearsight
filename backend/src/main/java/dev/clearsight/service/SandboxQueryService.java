package dev.clearsight.service;

import dev.clearsight.dto.response.SandboxStateResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface SandboxQueryService {
    SandboxStateResponse state(HttpServletRequest request, String sandboxId);
}

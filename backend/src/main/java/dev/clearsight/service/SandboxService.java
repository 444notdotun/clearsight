package dev.clearsight.service;

import dev.clearsight.dto.response.CreateSandboxResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface SandboxService {
    CreateSandboxResponse create(HttpServletRequest request);
}

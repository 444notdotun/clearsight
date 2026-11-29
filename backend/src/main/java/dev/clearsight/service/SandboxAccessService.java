package dev.clearsight.service;

import java.time.Instant;

import dev.clearsight.data.repository.SandboxRepository;
import jakarta.servlet.http.HttpServletRequest;

public interface SandboxAccessService {
    SandboxRepository.SandboxRow require(HttpServletRequest request, String sandboxId);

    SandboxRepository.SandboxRow require(HttpServletRequest request, String sandboxId, Instant now);

    String hashIp(String ip);
}

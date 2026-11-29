package dev.clearsight.service;

import dev.clearsight.dto.response.ScenarioRunResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface ScenarioService {
    ScenarioRunResponse run(HttpServletRequest request, String sandboxId, String name);
}

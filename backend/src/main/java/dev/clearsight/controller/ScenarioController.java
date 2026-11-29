package dev.clearsight.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.response.ScenarioRunResponse;
import dev.clearsight.service.ScenarioService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class ScenarioController {

    private final ScenarioService scenarios;

    public ScenarioController(ScenarioService scenarios) {
        this.scenarios = scenarios;
    }

    @PostMapping("/api/v1/sandboxes/{id}/scenarios/{name}")
    public ResponseEntity<ScenarioRunResponse> run(
            HttpServletRequest request, @PathVariable String id, @PathVariable String name) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(scenarios.run(request, id, name));
    }
}

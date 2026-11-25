package dev.clearsight.scenario;

import java.time.Clock;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.sandbox.SandboxService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class ScenarioController {

    private final SandboxService sandboxes;
    private final ScenarioService scenarios;
    private final Clock clock;

    public ScenarioController(SandboxService sandboxes, ScenarioService scenarios, Clock clock) {
        this.sandboxes = sandboxes;
        this.scenarios = scenarios;
        this.clock = clock;
    }

    @PostMapping("/api/v1/sandboxes/{id}/scenarios/{name}")
    public ResponseEntity<Map<String, Object>> run(
            HttpServletRequest request, @PathVariable String id, @PathVariable String name) {
        sandboxes.require(request, id, clock.instant());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(scenarios.run(id, name, clock.instant()));
    }
}

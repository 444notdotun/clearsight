package dev.clearsight.pairing;

import java.time.Clock;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/v1")
public class PairingController {

    private final PairingService pairing;
    private final Clock clock;

    public PairingController(PairingService pairing, Clock clock) {
        this.pairing = pairing;
        this.clock = clock;
    }

    @PostMapping("/pair/start")
    public ResponseEntity<Map<String, Object>> start(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(pairing.start(request, clock.instant()));
    }

    @GetMapping("/pair/{pairingId}")
    public Map<String, Object> poll(@PathVariable String pairingId) {
        return pairing.poll(pairingId, clock.instant());
    }

    @PostMapping("/sandboxes/{id}/pair")
    public ResponseEntity<Map<String, Object>> confirm(
            HttpServletRequest request, @PathVariable String id, @RequestBody Map<String, String> body) {
        pairing.confirm(request, id, body.get("code"), clock.instant());
        return ResponseEntity.ok(Map.of("paired", true));
    }
}

package dev.clearsight.screen;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.pairing.DeviceSessions;
import dev.clearsight.pairing.PairingService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class ScreenController {

    private final PairingService pairing;
    private final ScreenModelService screens;
    private final GestureService gestures;
    private final java.time.Clock clock;

    public ScreenController(PairingService pairing, ScreenModelService screens, GestureService gestures, java.time.Clock clock) {
        this.pairing = pairing;
        this.screens = screens;
        this.gestures = gestures;
        this.clock = clock;
    }

    @GetMapping("/api/v1/screen")
    public ResponseEntity<Map<String, Object>> screen(HttpServletRequest request, @RequestParam(required = false) Integer since) {
        DeviceSessions.Session session = pairing.requireSession(request);
        return screens.poll(session, since)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/v1/input")
    public Map<String, Object> input(HttpServletRequest request, @RequestBody InputBody body) {
        DeviceSessions.Session session = pairing.requireSession(request);
        return gestures.handle(session, body.orderId(), body.screenVersion(), body.action(), body.clientHoldMs(), clock.instant());
    }

    public record InputBody(String orderId, Integer screenVersion, String action, Long clientHoldMs) {
    }
}

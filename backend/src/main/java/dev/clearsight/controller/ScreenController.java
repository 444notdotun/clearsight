package dev.clearsight.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.request.GestureRequest;
import dev.clearsight.dto.response.GestureResponse;
import dev.clearsight.dto.response.ScreenResponse;
import dev.clearsight.service.GestureService;
import dev.clearsight.service.ScreenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
public class ScreenController {

    private final ScreenService screens;
    private final GestureService gestures;

    public ScreenController(ScreenService screens, GestureService gestures) {
        this.screens = screens;
        this.gestures = gestures;
    }

    @GetMapping("/api/v1/screen")
    public ResponseEntity<ScreenResponse> screen(HttpServletRequest request, @RequestParam(required = false) Integer since) {
        return screens.poll(request, since)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/v1/input")
    public ResponseEntity<GestureResponse> input(HttpServletRequest request, @Valid @RequestBody GestureRequest body) {
        return ResponseEntity.ok(gestures.handle(request, body));
    }
}

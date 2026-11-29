package dev.clearsight.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;

import dev.clearsight.dto.response.BybitEnvelopeResponse;
import dev.clearsight.service.BybitMockService;
import jakarta.servlet.http.HttpServletRequest;

@RestController
public class BybitMockController {

    private final BybitMockService mock;

    public BybitMockController(BybitMockService mock) {
        this.mock = mock;
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/pending/simplifyList", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<BybitEnvelopeResponse> list(HttpServletRequest request) {
        return ResponseEntity.ok(mock.list(request));
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/info", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<BybitEnvelopeResponse> info(HttpServletRequest request, @RequestBody JsonNode body) {
        return ResponseEntity.ok(mock.info(request, body));
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/finish", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<BybitEnvelopeResponse> finish(HttpServletRequest request, @RequestBody JsonNode body) {
        return ResponseEntity.ok(mock.finish(request, body));
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/message/send", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<BybitEnvelopeResponse> message(HttpServletRequest request, @RequestBody JsonNode body) {
        return ResponseEntity.ok(mock.message(request, body));
    }
}

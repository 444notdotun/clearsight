package dev.clearsight.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.request.ConfirmPairingRequest;
import dev.clearsight.dto.response.ConfirmPairingResponse;
import dev.clearsight.dto.response.PairingStatusResponse;
import dev.clearsight.dto.response.StartPairingResponse;
import dev.clearsight.service.PairingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
public class PairingController {

    private final PairingService pairing;

    public PairingController(PairingService pairing) {
        this.pairing = pairing;
    }

    @PostMapping("/pair/start")
    public ResponseEntity<StartPairingResponse> start(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(pairing.start(request));
    }

    @GetMapping("/pair/{pairingId}")
    public ResponseEntity<PairingStatusResponse> poll(@PathVariable String pairingId) {
        return ResponseEntity.ok(pairing.poll(pairingId));
    }

    @PostMapping("/sandboxes/{id}/pair")
    public ResponseEntity<ConfirmPairingResponse> confirm(
            HttpServletRequest request, @PathVariable String id, @Valid @RequestBody ConfirmPairingRequest body) {
        return ResponseEntity.ok(pairing.confirm(request, id, body));
    }
}

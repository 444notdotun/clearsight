package dev.clearsight.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.dto.request.AddOrderRequest;
import dev.clearsight.dto.request.SendBankCreditRequest;
import dev.clearsight.dto.response.CreateSandboxResponse;
import dev.clearsight.dto.response.ReleaseProbeResponse;
import dev.clearsight.dto.response.SandboxStateResponse;
import dev.clearsight.dto.response.SendBankCreditResponse;
import dev.clearsight.service.BankAlertService;
import dev.clearsight.service.ReleaseService;
import dev.clearsight.service.SandboxOrderService;
import dev.clearsight.service.SandboxQueryService;
import dev.clearsight.service.SandboxService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
public class SandboxController {

    private final SandboxService sandboxes;
    private final SandboxQueryService queries;
    private final SandboxOrderService orders;
    private final BankAlertService alerts;
    private final ReleaseService releases;

    public SandboxController(
            SandboxService sandboxes,
            SandboxQueryService queries,
            SandboxOrderService orders,
            BankAlertService alerts,
            ReleaseService releases) {
        this.sandboxes = sandboxes;
        this.queries = queries;
        this.orders = orders;
        this.alerts = alerts;
        this.releases = releases;
    }

    @PostMapping("/sandboxes")
    public ResponseEntity<CreateSandboxResponse> create(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sandboxes.create(request));
    }

    @GetMapping("/sandboxes/{id}/state")
    public ResponseEntity<SandboxStateResponse> state(HttpServletRequest request, @PathVariable String id) {
        return ResponseEntity.ok(queries.state(request, id));
    }

    @PostMapping("/sandboxes/{id}/bank-credits")
    public ResponseEntity<SendBankCreditResponse> bankCredit(
            HttpServletRequest request, @PathVariable String id, @Valid @RequestBody SendBankCreditRequest body) {
        return ResponseEntity.accepted().body(alerts.send(request, id, body));
    }

    @PostMapping("/sandboxes/{id}/orders/{orderId}/release")
    public ResponseEntity<ReleaseProbeResponse> release(
            HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        return ResponseEntity.accepted().body(releases.probe(request, id, orderId));
    }

    @PostMapping("/sandboxes/{id}/orders")
    public ResponseEntity<Void> addOrder(
            HttpServletRequest request, @PathVariable String id, @Valid @RequestBody AddOrderRequest body) {
        orders.add(request, id, body);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/sandboxes/{id}/orders/{orderId}/mark-paid")
    public ResponseEntity<Void> markPaid(
            HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        orders.markPaid(request, id, orderId);
        return ResponseEntity.ok().build();
    }
}

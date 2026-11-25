package dev.clearsight.sandbox;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.clearsight.money.Kobo;
import dev.clearsight.order.OrderRepository;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/v1")
public class SandboxController {

    private final SandboxService sandboxes;
    private final OrderRepository orders;
    private final Clock clock;

    public SandboxController(SandboxService sandboxes, OrderRepository orders, Clock clock) {
        this.sandboxes = sandboxes;
        this.orders = orders;
        this.clock = clock;
    }

    @PostMapping("/sandboxes")
    public ResponseEntity<Map<String, Object>> create(HttpServletRequest request) {
        SandboxService.Created created = sandboxes.create(request, clock.instant());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "sandboxId", created.sandboxId(),
                "sandboxToken", created.sandboxToken(),
                "expiresAt", created.expiresAt(),
                "seller", SandboxService.Seller.demo()));
    }

    @GetMapping("/sandboxes/{id}/state")
    public Map<String, Object> state(HttpServletRequest request, @PathVariable String id) {
        SandboxRepository.SandboxRow sandbox = sandboxes.require(request, id, clock.instant());
        List<Map<String, Object>> projected = orders.list(id).stream().map(order -> {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("orderId", order.id());
            row.put("last4", order.id().substring(order.id().length() - 4));
            row.put("amountNgn", order.amountKobo() == null ? null : Kobo.formatNgn(order.amountKobo()));
            row.put("buyer", order.buyer());
            row.put("bybitStatus", order.bybitStatus());
            row.put("state", order.state());
            row.put("reason", order.reason());
            return row;
        }).toList();
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("orders", projected);
        body.put("chat", List.of());
        body.put("unboundCredits", List.of());
        body.put("glassesPaired", false);
        body.put("expiresAt", sandbox.expiresAt());
        return body;
    }

    @PostMapping("/sandboxes/{id}/orders")
    public ResponseEntity<Void> addOrder(
            HttpServletRequest request, @PathVariable String id, @RequestBody Map<String, String> body) {
        sandboxes.require(request, id, clock.instant());
        sandboxes.addOrder(
                id,
                body.get("orderId"),
                body.get("buyerRealName"),
                body.get("quantity"),
                body.get("amount"),
                clock.instant());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/sandboxes/{id}/orders/{orderId}/mark-paid")
    public ResponseEntity<Void> markPaid(
            HttpServletRequest request, @PathVariable String id, @PathVariable String orderId) {
        sandboxes.require(request, id, clock.instant());
        sandboxes.markPaid(id, orderId, clock.instant());
        return ResponseEntity.ok().build();
    }
}

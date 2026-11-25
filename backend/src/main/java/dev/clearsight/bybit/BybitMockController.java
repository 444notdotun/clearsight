package dev.clearsight.bybit;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.servlet.http.HttpServletRequest;

@RestController
public class BybitMockController {

    private final MockBybitRepository orders;
    private final Clock clock;

    public BybitMockController(MockBybitRepository orders, Clock clock) {
        this.orders = orders;
        this.clock = clock;
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/pending/simplifyList", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> list(HttpServletRequest request) {
        String sandboxId = sandbox(request);
        List<Map<String, Object>> items = orders.listOpen(sandboxId).stream().map(order -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", order.orderId());
            item.put("status", order.status());
            item.put("amount", order.amount());
            return item;
        }).toList();
        return ok(Map.of("items", items));
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/info", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> info(HttpServletRequest request, @RequestBody JsonNode body) {
        String sandboxId = sandbox(request);
        String orderId = text(body, "orderId");
        return orders.find(sandboxId, orderId)
                .map(order -> ok(orderPayload(order)))
                .orElseGet(() -> fail(10001, "order not found"));
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/finish", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> finish(HttpServletRequest request, @RequestBody JsonNode body) {
        String sandboxId = sandbox(request);
        String orderId = text(body, "orderId");
        orders.noteFinishAttempt();
        return orders.find(sandboxId, orderId).map(order -> {
            if (order.status() == 20) {
                orders.updateStatus(sandboxId, orderId, 50);
                return ok(null);
            }
            return fail(140001, "order not finishable");
        }).orElseGet(() -> fail(10001, "order not found"));
    }

    @PostMapping(path = "/bybit-mock/v5/p2p/order/message/send", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> message(HttpServletRequest request, @RequestBody JsonNode body) {
        String sandboxId = sandbox(request);
        String orderId = text(body, "orderId");
        String msgUuid = text(body, "msgUuid");
        String message = text(body, "message");
        if (orderId == null || msgUuid == null || message == null || orders.find(sandboxId, orderId).isEmpty()) {
            return fail(10001, "params error");
        }
        orders.insertMessage(sandboxId, orderId, msgUuid, message);
        return ok(null);
    }

    private static String sandbox(HttpServletRequest request) {
        return (String) request.getAttribute(BybitSignatureFilter.SANDBOX_ATTR);
    }

    private static String text(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value.isBlank() ? null : value;
    }

    private Map<String, Object> orderPayload(MockBybitRepository.MockOrder order) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", order.orderId());
        result.put("side", order.side());
        result.put("tokenId", order.tokenId());
        result.put("currencyId", order.currencyId());
        result.put("price", order.price());
        result.put("quantity", order.quantity());
        result.put("amount", order.amount());
        result.put("status", order.status());
        result.put("buyerRealName", order.buyerRealName());
        result.put("sellerRealName", order.sellerRealName());
        result.put("createDate", Long.toString(order.createDate().toEpochMilli()));
        result.put("transferLastSeconds", "900");
        result.put("demo", true);
        result.put("simulated", true);
        return result;
    }

    private Map<String, Object> ok(Object result) {
        return envelope(0, "SUCCESS", result);
    }

    private Map<String, Object> fail(int code, String message) {
        return envelope(code, message, null);
    }

    private Map<String, Object> envelope(int code, String message, Object result) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ret_code", code);
        body.put("ret_msg", message);
        body.put("result", result);
        body.put("ext_code", "");
        body.put("ext_info", Map.of());
        body.put("time_now", String.format(java.util.Locale.US, "%.3f", clock.millis() / 1000.0));
        return body;
    }
}

package dev.clearsight.service.impl;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;

import dev.clearsight.config.BybitSignatureFilter;
import dev.clearsight.data.repository.MockBybitRepository;
import dev.clearsight.dto.response.BybitEnvelopeResponse;
import dev.clearsight.service.BybitMockService;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class BybitMockServiceImpl implements BybitMockService {

    private final MockBybitRepository orders;
    private final Clock clock;

    public BybitMockServiceImpl(MockBybitRepository orders, Clock clock) {
        this.orders = orders;
        this.clock = clock;
    }

    @Override
    public BybitEnvelopeResponse list(HttpServletRequest request) {
        List<Map<String, Object>> items = orders.listOpen(sandboxId(request)).stream().map(order -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", order.orderId());
            item.put("status", order.status());
            item.put("amount", order.amount());
            return item;
        }).toList();
        return ok(Map.of("items", items));
    }

    @Override
    public BybitEnvelopeResponse info(HttpServletRequest request, JsonNode body) {
        return orders.find(sandboxId(request), text(body, "orderId"))
                .map(order -> ok(orderPayload(order)))
                .orElseGet(() -> fail(10001, "order not found"));
    }

    @Override
    public BybitEnvelopeResponse finish(HttpServletRequest request, JsonNode body) {
        String sandboxId = sandboxId(request);
        String orderId = text(body, "orderId");
        orders.noteFinishAttempt();
        return orders.find(sandboxId, orderId).map(order -> finishOrder(sandboxId, orderId, order.status()))
                .orElseGet(() -> fail(10001, "order not found"));
    }

    @Override
    public BybitEnvelopeResponse message(HttpServletRequest request, JsonNode body) {
        String sandboxId = sandboxId(request);
        String orderId = text(body, "orderId");
        String msgUuid = text(body, "msgUuid");
        String message = text(body, "message");
        if (orderId == null || msgUuid == null || message == null || orders.find(sandboxId, orderId).isEmpty()) {
            return fail(10001, "params error");
        }
        orders.insertMessage(sandboxId, orderId, msgUuid, message);
        return ok(null);
    }

    private BybitEnvelopeResponse finishOrder(String sandboxId, String orderId, int status) {
        if (status != 20) {
            return fail(140001, "order not finishable");
        }
        orders.updateStatus(sandboxId, orderId, 50);
        return ok(null);
    }

    private static String sandboxId(HttpServletRequest request) {
        return (String) request.getAttribute(BybitSignatureFilter.SANDBOX_ATTR);
    }

    private static String text(JsonNode body, String field) {
        if (body == null) {
            return null;
        }
        JsonNode node = body.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value.isBlank() ? null : value;
    }

    private Map<String, Object> orderPayload(dev.clearsight.data.model.MockOrder order) {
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

    private BybitEnvelopeResponse ok(Object result) {
        return envelope(0, "SUCCESS", result);
    }

    private BybitEnvelopeResponse fail(int code, String message) {
        return envelope(code, message, null);
    }

    private BybitEnvelopeResponse envelope(int code, String message, Object result) {
        return new BybitEnvelopeResponse(
                code,
                message,
                result,
                "",
                Map.of(),
                String.format(Locale.US, "%.3f", clock.millis() / 1000.0));
    }
}

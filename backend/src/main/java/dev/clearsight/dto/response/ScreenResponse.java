package dev.clearsight.dto.response;

import java.util.Map;

public record ScreenResponse(
        int version,
        int screenVersion,
        String screen,
        String orderId,
        TextBlockResponse header,
        TextBlockResponse body,
        TextBlockResponse hint,
        Map<String, String> inputs,
        boolean releaseLocked) {
}

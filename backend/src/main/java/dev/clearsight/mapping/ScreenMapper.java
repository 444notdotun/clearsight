package dev.clearsight.mapping;

import java.util.LinkedHashMap;
import java.util.Map;

import dev.clearsight.data.model.GlassesOrder;
import dev.clearsight.data.repository.DeviceSessions;
import dev.clearsight.dto.response.ScreenResponse;
import dev.clearsight.dto.response.TextBlockResponse;

public final class ScreenMapper {

    private ScreenMapper() {
    }

    public static ScreenResponse toResponse(DeviceSessions.Session session, GlassesOrder order, ScreenCopy.Card card) {
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("CLICK", card.click());
        inputs.put("SWIPE_DOWN", "NEXT_ORDER");
        inputs.put("SWIPE_UP", "PREV_ORDER");
        inputs.put("DOUBLE_CLICK", "S8c".equals(card.id()) ? "CANCEL" : "EXIT");
        inputs.put("LONG_PRESS", card.longPress());
        return new ScreenResponse(
                session.version(),
                order == null ? 0 : order.screenVersion(),
                card.id(),
                order == null ? null : order.id(),
                new TextBlockResponse(card.header(), 4),
                new TextBlockResponse(card.body(), 3),
                new TextBlockResponse(card.hint(), 2),
                inputs,
                card.releaseLocked());
    }
}

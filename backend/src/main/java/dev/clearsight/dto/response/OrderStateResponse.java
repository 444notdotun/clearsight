package dev.clearsight.dto.response;

import java.math.BigDecimal;

public record OrderStateResponse(
        String orderId,
        String last4,
        String amountNgn,
        String buyer,
        int bybitStatus,
        String state,
        String reason,
        BigDecimal nameScore,
        boolean inRotation,
        String screen) {
}

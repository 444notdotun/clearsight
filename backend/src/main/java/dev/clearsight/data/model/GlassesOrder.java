package dev.clearsight.data.model;

import java.time.Instant;

public record GlassesOrder(
        String id,
        String state,
        String reason,
        String buyer,
        String quantity,
        Long amountKobo,
        Integer namePercent,
        int bybitStatus,
        int screenVersion,
        Instant noticeSentAt,
        String payer,
        Long paidKobo) {
}

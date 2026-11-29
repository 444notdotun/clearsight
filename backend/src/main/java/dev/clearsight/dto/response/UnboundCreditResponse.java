package dev.clearsight.dto.response;

import java.time.Instant;

public record UnboundCreditResponse(
        String reference,
        long amountKobo,
        String senderName,
        Instant paidAt,
        boolean demo) {
}

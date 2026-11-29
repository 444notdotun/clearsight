package dev.clearsight.data.model;

import java.time.Instant;

public record MockOrder(
        String orderId,
        int side,
        String tokenId,
        String currencyId,
        String price,
        String quantity,
        String amount,
        int status,
        String buyerRealName,
        String sellerRealName,
        Instant createDate) {
}

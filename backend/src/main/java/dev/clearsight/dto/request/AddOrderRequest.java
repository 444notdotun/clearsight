package dev.clearsight.dto.request;

import jakarta.validation.constraints.NotBlank;

public record AddOrderRequest(
        @NotBlank String orderId,
        @NotBlank String buyerRealName,
        @NotBlank String quantity,
        @NotBlank String amount) {
}

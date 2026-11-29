package dev.clearsight.dto.request;

import jakarta.validation.constraints.NotBlank;

public record GestureRequest(
        String orderId,
        Integer screenVersion,
        @NotBlank String action,
        Long clientHoldMs) {
}

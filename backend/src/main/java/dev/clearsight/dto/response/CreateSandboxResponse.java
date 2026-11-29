package dev.clearsight.dto.response;

import java.time.Instant;

public record CreateSandboxResponse(
        String sandboxId,
        String sandboxToken,
        Instant expiresAt,
        SellerResponse seller) {
}

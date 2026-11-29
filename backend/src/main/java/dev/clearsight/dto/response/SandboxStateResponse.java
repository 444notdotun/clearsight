package dev.clearsight.dto.response;

import java.time.Instant;
import java.util.List;

public record SandboxStateResponse(
        List<OrderStateResponse> orders,
        List<String> chat,
        List<UnboundCreditResponse> unboundCredits,
        boolean glassesPaired,
        Instant expiresAt) {
}

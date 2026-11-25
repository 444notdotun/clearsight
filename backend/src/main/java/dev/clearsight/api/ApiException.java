package dev.clearsight.api;

import org.springframework.http.HttpStatus;

public final class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;
    private final String detailText;
    private final Integer retryAfterSeconds;

    private ApiException(HttpStatus status, String code, String title, String detailText, Integer retryAfterSeconds) {
        super(code);
        this.status = status;
        this.code = code;
        this.title = title;
        this.detailText = detailText;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public static ApiException unauthenticated() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Unauthenticated",
                "Authentication required.", null);
    }

    public static ApiException sandboxNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SANDBOX_NOT_FOUND", "Sandbox not found",
                "No such sandbox.", null);
    }

    public static ApiException sandboxExpired() {
        return new ApiException(HttpStatus.GONE, "SANDBOX_EXPIRED", "Sandbox expired",
                "This sandbox has expired.", null);
    }

    public static ApiException sandboxCapacity(int retryAfterSeconds) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SANDBOX_CAPACITY", "Sandbox capacity",
                "Too many active sandboxes.", retryAfterSeconds);
    }

    public static ApiException badSignature() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "BAD_SIGNATURE", "Bad signature",
                "The bank alert signature was rejected.", null);
    }

    public static ApiException payloadTooLarge() {
        return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Payload too large",
                "The body is over 64 KB.", null);
    }

    public static ApiException unroutable(String field) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNROUTABLE", "Unroutable", field, null);
    }

    public static ApiException notReleasable() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_RELEASABLE", "Not releasable",
                "Release is refused.", null);
    }

    public static ApiException rateLimited(int retryAfterSeconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Rate limited",
                "Too many sandbox requests.", retryAfterSeconds);
    }

    public static ApiException validation(String field) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation failed",
                field, null);
    }

    public static ApiException pairingExpired() {
        return new ApiException(HttpStatus.GONE, "PAIRING_EXPIRED", "Pairing expired",
                "The code has expired.", null);
    }

    public static ApiException pairingLocked(int retryAfterSeconds) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "PAIRING_LOCKED", "Pairing locked",
                "Too many wrong codes.", retryAfterSeconds);
    }

    public static ApiException pairingNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "PAIRING_NOT_FOUND", "Pairing not found",
                "No matching code.", null);
    }

    public static ApiException pairingCapacity() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PAIRING_CAPACITY", "Pairing capacity",
                "Too many pending codes.", 30);
    }

    public static ApiException sessionRevoked() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Session revoked",
                "This glasses session was replaced.", null);
    }

    public static ApiException holdTooShort(long heldMs) {
        return new ApiException(HttpStatus.CONFLICT, "HOLD_TOO_SHORT", "Hold too short",
                "Held " + heldMs + " ms; 2000 ms required.", null);
    }

    public static ApiException staleScreen() {
        return new ApiException(HttpStatus.CONFLICT, "STALE_SCREEN", "Stale screen",
                "The order changed. Look again.", null);
    }

    public static ApiException confirmExpired() {
        return new ApiException(HttpStatus.CONFLICT, "CONFIRM_EXPIRED", "Confirm expired",
                "The confirm window closed.", null);
    }

    public static ApiException notReleased() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_RELEASED", "Not released",
                "Evidence is available after release.", null);
    }

    public static ApiException scenarioBusy() {
        return new ApiException(HttpStatus.CONFLICT, "SCENARIO_BUSY", "Scenario busy",
                "Another scenario is still running.", null);
    }

    public static ApiException scenarioAlreadyRun() {
        return new ApiException(HttpStatus.CONFLICT, "SCENARIO_ALREADY_RUN", "Scenario already run",
                "This scenario already ran in this sandbox.", null);
    }

    public static ApiException scenarioOutOfOrder() {
        return new ApiException(HttpStatus.CONFLICT, "SCENARIO_OUT_OF_ORDER", "Scenario out of order",
                "Run the scenarios in page order.", null);
    }

    public static ApiException limitReached(String detail) {
        return new ApiException(HttpStatus.CONFLICT, "LIMIT_REACHED", "Limit reached", detail, null);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }

    public String detailText() {
        return detailText;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public String slug() {
        return code.toLowerCase().replace('_', '-');
    }
}

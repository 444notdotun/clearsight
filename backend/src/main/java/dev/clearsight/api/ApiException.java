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

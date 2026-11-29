package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class RateLimitedException extends ApiProblem {

    public RateLimitedException(int retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Rate limited", "Too many sandbox requests.", retryAfterSeconds);
    }
}

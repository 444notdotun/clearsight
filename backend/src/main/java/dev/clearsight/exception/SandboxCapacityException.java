package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class SandboxCapacityException extends ApiProblem {

    public SandboxCapacityException(int retryAfterSeconds) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SANDBOX_CAPACITY", "Sandbox capacity", "Too many active sandboxes.", retryAfterSeconds);
    }
}

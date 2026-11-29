package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class SandboxExpiredException extends ApiProblem {

    public SandboxExpiredException() {
        super(HttpStatus.GONE, "SANDBOX_EXPIRED", "Sandbox expired", "This sandbox has expired.", null);
    }
}

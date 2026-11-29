package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class SandboxNotFoundException extends ApiProblem {

    public SandboxNotFoundException() {
        super(HttpStatus.NOT_FOUND, "SANDBOX_NOT_FOUND", "Sandbox not found", "No such sandbox.", null);
    }
}

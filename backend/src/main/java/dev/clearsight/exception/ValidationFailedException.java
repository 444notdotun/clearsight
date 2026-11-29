package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class ValidationFailedException extends ApiProblem {

    public ValidationFailedException(String field) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation failed", field, null);
    }
}

package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class UnroutableException extends ApiProblem {

    public UnroutableException(String field) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "UNROUTABLE", "Unroutable", field, null);
    }
}

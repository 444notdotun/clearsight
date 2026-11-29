package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class LimitReachedException extends ApiProblem {

    public LimitReachedException(String detail) {
        super(HttpStatus.CONFLICT, "LIMIT_REACHED", "Limit reached", detail, null);
    }
}

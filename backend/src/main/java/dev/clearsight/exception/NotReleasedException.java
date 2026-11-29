package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class NotReleasedException extends ApiProblem {

    public NotReleasedException() {
        super(HttpStatus.CONFLICT, "NOT_RELEASED", "Not released", "Evidence is available after release.", null);
    }
}

package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class NotReleasableException extends ApiProblem {

    public NotReleasableException() {
        super(HttpStatus.CONFLICT, "NOT_RELEASABLE", "Not releasable", "Release is refused.", null);
    }
}

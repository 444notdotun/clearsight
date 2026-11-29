package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class SessionRevokedException extends ApiProblem {

    public SessionRevokedException() {
        super(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Session revoked", "This glasses session was replaced.", null);
    }
}

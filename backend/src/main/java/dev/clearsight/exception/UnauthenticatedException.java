package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class UnauthenticatedException extends ApiProblem {

    public UnauthenticatedException() {
        super(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Unauthenticated", "Authentication required.", null);
    }
}

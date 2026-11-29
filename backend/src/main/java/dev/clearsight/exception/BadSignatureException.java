package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class BadSignatureException extends ApiProblem {

    public BadSignatureException() {
        super(HttpStatus.UNAUTHORIZED, "BAD_SIGNATURE", "Bad signature", "The bank alert signature was rejected.", null);
    }
}

package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class PairingLockedException extends ApiProblem {

    public PairingLockedException(int retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, "PAIRING_LOCKED", "Pairing locked", "Too many wrong codes.", retryAfterSeconds);
    }
}

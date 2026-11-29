package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class PairingCapacityException extends ApiProblem {

    public PairingCapacityException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "PAIRING_CAPACITY", "Pairing capacity", "Too many pending codes.", 30);
    }
}

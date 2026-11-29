package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class PairingExpiredException extends ApiProblem {

    public PairingExpiredException() {
        super(HttpStatus.GONE, "PAIRING_EXPIRED", "Pairing expired", "The code has expired.", null);
    }
}

package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class PairingNotFoundException extends ApiProblem {

    public PairingNotFoundException() {
        super(HttpStatus.NOT_FOUND, "PAIRING_NOT_FOUND", "Pairing not found", "No matching code.", null);
    }
}

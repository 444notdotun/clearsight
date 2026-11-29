package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class StaleScreenException extends ApiProblem {

    public StaleScreenException() {
        super(HttpStatus.CONFLICT, "STALE_SCREEN", "Stale screen", "The order changed. Look again.", null);
    }
}

package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class ConfirmExpiredException extends ApiProblem {

    public ConfirmExpiredException() {
        super(HttpStatus.CONFLICT, "CONFIRM_EXPIRED", "Confirm expired", "The confirm window closed.", null);
    }
}

package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class HoldTooShortException extends ApiProblem {

    public HoldTooShortException(long heldMs) {
        super(HttpStatus.CONFLICT, "HOLD_TOO_SHORT", "Hold too short", "Held " + heldMs + " ms; 2000 ms required.", null);
    }
}

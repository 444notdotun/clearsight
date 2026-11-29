package dev.clearsight.exception;

import org.springframework.http.HttpStatus;

public class PayloadTooLargeException extends ApiProblem {

    public PayloadTooLargeException() {
        super(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Payload too large", "The body is over 64 KB.", null);
    }
}

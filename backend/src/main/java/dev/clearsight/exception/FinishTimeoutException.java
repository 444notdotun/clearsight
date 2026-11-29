package dev.clearsight.exception;

public class FinishTimeoutException extends RuntimeException {

    public FinishTimeoutException() {
        super("finish timed out");
    }
}

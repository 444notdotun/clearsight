package dev.clearsight.bybit;

public class FinishTimeoutException extends RuntimeException {

    public FinishTimeoutException() {
        super("finish timed out");
    }
}

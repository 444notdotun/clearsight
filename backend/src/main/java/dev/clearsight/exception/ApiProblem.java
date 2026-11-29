package dev.clearsight.exception;

import java.util.Locale;

import org.springframework.http.HttpStatus;

public abstract class ApiProblem extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;
    private final String detailText;
    private final Integer retryAfterSeconds;

    protected ApiProblem(HttpStatus status, String code, String title, String detailText, Integer retryAfterSeconds) {
        super(code);
        this.status = status;
        this.code = code;
        this.title = title;
        this.detailText = detailText;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }

    public String detailText() {
        return detailText;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public String slug() {
        return code.toLowerCase(Locale.ROOT).replace('_', '-');
    }
}

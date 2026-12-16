package com.kronos.benchmark.mock.exception;

import org.springframework.http.HttpStatus;

/** An expected refusal with its HTTP status and error code. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    /** Refusals are part of normal operation under load, so they do not need a stack trace. */
    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }
}

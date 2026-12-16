package com.kronos.benchmark.core.exception;

/** Base of all errors that Kronos explains to the user. Messages must never contain credentials. */
public class KronosException extends RuntimeException {

    public KronosException(String message) {
        super(message);
    }

    public KronosException(String message, Throwable cause) {
        super(message, cause);
    }
}

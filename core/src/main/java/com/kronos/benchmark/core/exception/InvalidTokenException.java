package com.kronos.benchmark.core.exception;

/** The token was missing, forged, expired or meant for another service. */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String reason) {
        super(reason);
    }
}

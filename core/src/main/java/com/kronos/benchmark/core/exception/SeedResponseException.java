package com.kronos.benchmark.core.exception;

/** The seed answer does not have the promised content. */
public class SeedResponseException extends KronosException {

    public SeedResponseException(String message) {
        super(message);
    }
}

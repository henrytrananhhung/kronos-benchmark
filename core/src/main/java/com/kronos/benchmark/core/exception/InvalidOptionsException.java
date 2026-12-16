package com.kronos.benchmark.core.exception;

/** The chosen options do not fit the preset. */
public class InvalidOptionsException extends KronosException {

    public InvalidOptionsException(String message) {
        super(message);
    }
}

package com.kronos.benchmark.core.exception;

/** An amount cannot be represented exactly. */
public class MoneyException extends KronosException {

    public MoneyException(String message) {
        super(message);
    }
}

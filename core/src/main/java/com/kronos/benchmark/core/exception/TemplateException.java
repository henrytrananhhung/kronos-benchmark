package com.kronos.benchmark.core.exception;

/** A request template cannot be filled, for example because a variable has no value. */
public class TemplateException extends KronosException {

    public TemplateException(String message) {
        super(message);
    }
}

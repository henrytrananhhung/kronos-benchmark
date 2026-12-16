package com.kronos.benchmark.worker.exception;

import com.kronos.benchmark.core.exception.KronosException;

/** The worker must not start, for example because another one is running. Nothing was changed. */
public class RefusedException extends KronosException {

    public RefusedException(String message) {
        super(message);
    }
}

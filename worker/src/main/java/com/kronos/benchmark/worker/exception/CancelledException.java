package com.kronos.benchmark.worker.exception;

import com.kronos.benchmark.core.exception.KronosException;

/** The operator stopped the run. */
public class CancelledException extends KronosException {

    public CancelledException() {
        super("The run was cancelled");
    }
}

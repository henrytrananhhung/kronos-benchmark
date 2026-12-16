package com.kronos.benchmark.worker.exception;

/** Another worker or k6 is still alive. Trying again later can succeed, forcing it cannot. */
public class BusyException extends RefusedException {

    public BusyException(String message) {
        super(message);
    }
}

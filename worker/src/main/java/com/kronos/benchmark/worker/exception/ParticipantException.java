package com.kronos.benchmark.worker.exception;

import com.kronos.benchmark.core.exception.KronosException;

/** The application did not answer, or not as the contract says. */
public class ParticipantException extends KronosException {

    public ParticipantException(String message) {
        super(message);
    }
}

package com.kronos.benchmark.worker.launcher;

import java.time.Duration;

/**
 * What can be said about Kronos at one moment.
 *
 * @param since how long it has been on or starting; null when it is neither, or when that is not known
 */
record Status(State state, Duration since) {

    enum State {
        ON,
        OFF,
        /** Off, although somebody has just started it. */
        DID_NOT_START,
        MACHINE_STARTING,
        /** The machine is on, and the portal does not answer yet. */
        KRONOS_STARTING,
        STOPPING,
        MAINTENANCE,
        /** The machine is on, and the portal has just stopped answering: before every stop, and while it starts again. */
        CLOSED,
        /** The machine is on, but the portal has not answered for long. */
        NOT_ANSWERING,
        UNKNOWN
    }

    static Status of(State state) {
        return new Status(state, null);
    }

    boolean mayBeStarted() {
        return state == State.OFF || state == State.DID_NOT_START;
    }
}

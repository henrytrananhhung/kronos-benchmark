package com.kronos.benchmark.worker.result;

public enum CheckGroup {
    RESERVATION,
    FINANCIAL,
    RECONCILIATION,
    PERFORMANCE,
    CLEANUP,
    /** Only in the conformance of a run, never in an execution. */
    AUTHENTICATION
}

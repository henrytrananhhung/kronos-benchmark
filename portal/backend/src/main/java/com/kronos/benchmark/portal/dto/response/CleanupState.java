package com.kronos.benchmark.portal.dto.response;

/** Whether the test data of a finished run is still in the application. Apart from the verdict (decision 100). */
public enum CleanupState {
    /** Kept for investigation until a person asks for the cleanup. Blocks new runs at the same target. */
    KEPT,
    /** A person asked for the cleanup, and the worker has not finished it yet. */
    CLEANING,
    /** The last cleanup failed. The data stays until a cleanup is confirmed. */
    FAILED,
    /** Left over by mistake, for example after a crash. The worker retries by itself. */
    LEFTOVER,
    /** Removed and confirmed. */
    CLEAN
}

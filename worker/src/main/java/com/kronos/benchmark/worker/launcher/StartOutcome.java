package com.kronos.benchmark.worker.launcher;

/** What became of somebody's wish to start Kronos. */
enum StartOutcome {
    DONE,
    /** It is on, starting, switching off or in maintenance. The page says which. */
    NOT_OFF,
    NO_ACCESS,
    ACCESS_UNKNOWN,
    FAILED
}

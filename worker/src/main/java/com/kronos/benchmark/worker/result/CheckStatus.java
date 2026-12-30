package com.kronos.benchmark.worker.result;

/** The outcome of one rule. What it means for the verdict is in {@code Verifier}. */
public enum CheckStatus {
    PASS,
    FAIL,
    INCOMPLETE,
    INVALID,
    NOT_APPLICABLE,
    NOT_VERIFIED,
    /**
     * A measurement that is shown but not judged, because its limit is only proposed. It never changes the verdict.
     * Results before benchmark definition version 3 do not have it.
     */
    REPORTED
}

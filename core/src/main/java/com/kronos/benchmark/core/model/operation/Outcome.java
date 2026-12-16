package com.kronos.benchmark.core.model.operation;

/** Normalized meaning of one answer. */
public enum Outcome {
    /** Done and stored. Must appear in the audit. */
    SUCCESS,
    /** A business refusal. Final, and nothing may be charged. */
    REJECTED,
    /** Accepted but not finished. The audit decides. */
    PENDING,
    /** Overloaded. A commit may still exist. */
    CAPACITY_ERROR,
    /** An answer that no rule describes. A commit may still exist. */
    TECHNICAL_ERROR,
    /** Timeout or broken connection. A commit may still exist. */
    UNKNOWN;

    /** Whether the application may have stored something although Kronos has no confirmation. */
    public boolean mayHaveCommitted() {
        return this == PENDING || this == CAPACITY_ERROR || this == TECHNICAL_ERROR || this == UNKNOWN;
    }
}

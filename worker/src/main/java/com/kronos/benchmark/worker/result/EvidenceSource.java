package com.kronos.benchmark.worker.result;

/** Where the facts of a check come from. */
public enum EvidenceSource {
    /** Seen by Kronos from outside. */
    OBSERVED,
    /** Taken from the audit. */
    PARTICIPANT_REPORTED,
    BOTH,
    NONE
}

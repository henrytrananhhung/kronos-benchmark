package com.kronos.benchmark.mock.model;

/** Deliberate mistakes. Kronos must find each of them. */
public enum Fault {
    /** A taken space is sometimes given to a second user. */
    DOUBLE_BOOKING,
    /** A reservation is sometimes charged twice. */
    DOUBLE_CHARGE,
    /** A deposit is sometimes confirmed but not stored. */
    LOST_DEPOSIT,
    /** The audit cannot say anything about money. */
    MISSING_AUDIT_EVIDENCE
}

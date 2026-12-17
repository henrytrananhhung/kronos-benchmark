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
    MISSING_AUDIT_EVIDENCE,
    /** The audit of a batch that is not cleaned yet answers with an error. */
    NO_AUDIT,
    /** The first two questions for the status of a batch are refused with 503. */
    BUSY_AUDIT,
    /** The status says that everything is finished, and also that operations are open. */
    CONTRADICTING_STATUS,
    /** Accepted work is never done. */
    WORK_NEVER_ENDS,
    /** The audit does not mention one accepted request. */
    LOST_OPERATION,
    /** The audit calls one accepted request by the wrong type. */
    WRONG_OPERATION_TYPE,
    /** The audit assigns one accepted request to another user. */
    WRONG_OPERATION_USER,
    /** The audit reports two different outcomes for one accepted request. */
    CONTRADICTING_OPERATION,
    /** One accepted request is reported as completed an hour before it was sent. */
    IMPOSSIBLE_COMPLETION
}

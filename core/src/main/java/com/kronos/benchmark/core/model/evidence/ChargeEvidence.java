package com.kronos.benchmark.core.model.evidence;

/** What the application really stores about charges. */
public enum ChargeEvidence {
    /** One stored record per charge. */
    TRANSACTIONS,
    /** Only a sum per account. */
    AGGREGATE,
    UNAVAILABLE
}

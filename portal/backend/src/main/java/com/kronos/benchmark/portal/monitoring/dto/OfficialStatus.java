package com.kronos.benchmark.portal.monitoring.dto;

import java.time.Instant;
import java.util.List;

/**
 * Whether a run counts as a complete official benchmark (decision 108). Apart from the verdict: a valid FAIL with complete
 * evidence is a complete official benchmark, and missing evidence never changes a verdict.
 *
 * @param reasons       sentences for whatever is not complete, without names of resources
 * @param nextAttemptAt when Kronos asks Google again for what is missing, or null
 */
public record OfficialStatus(RecordStatus record, EvidenceStatus evidence, List<String> reasons, Instant nextAttemptAt) {

    public enum RecordStatus {
        /** Official, executed, and its evidence is complete or not required. */
        COMPLETE,
        EVIDENCE_PENDING,
        EVIDENCE_INCOMPLETE,
        /** Ended before or during the load without all executions. Never complete. */
        NOT_EXECUTED,
        /** A trial or a custom benchmark. */
        NOT_OFFICIAL,
        /** Started before decision 108, or from the command line. */
        NOT_ASSESSED
    }

    public enum EvidenceStatus { COMPLETE, PENDING, INCOMPLETE, NOT_REQUIRED, NOT_ASSESSED }

    public OfficialStatus {
        reasons = List.copyOf(reasons);
    }
}

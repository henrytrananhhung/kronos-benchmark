package com.kronos.benchmark.worker.result;

import java.util.List;
import lombok.With;

/** Result of one rule. */
public record Check(
        String id,
        CheckGroup group,
        @With Status status,
        String description,
        String expected,
        @With String actual,
        EvidenceSource evidence,
        List<String> offenders,
        int offenderCount,
        String hint) {

    private static final int SHOWN_OFFENDERS = 20;

    public enum Status {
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

    /** Shows only the first offenders, but keeps their number. */
    public Check {
        offenders = List.copyOf(offenders.subList(0, Math.min(SHOWN_OFFENDERS, offenders.size())));
    }

    /** The fixed part of a check. */
    public record Rule(String id, CheckGroup group, String description, String expected, EvidenceSource evidence) {

        /** Fails when there is at least one offender. */
        public Check judge(String actual, List<String> offenders, String hint) {
            return result(offenders.isEmpty() ? Status.PASS : Status.FAIL, actual, offenders,
                    offenders.isEmpty() ? null : hint);
        }

        /**
         * A proven offender always fails the rule. Without one, offenders that missing evidence could explain leave it
         * open.
         */
        public Check judge(String actual, List<String> proven, List<String> unproven, String hint) {
            return proven.isEmpty() && !unproven.isEmpty()
                    ? result(Status.INCOMPLETE, actual + ". Evidence is missing to judge the rest", unproven,
                            "Complete the evidence first, see the group \"reconciliation\"")
                    : judge(actual, proven, hint);
        }

        public Check result(Status status, String actual) {
            return result(status, actual, List.of(), null);
        }

        public Check result(Status status, String actual, List<String> offenders, String hint) {
            return new Check(id, group, status, description, expected, actual, evidence, offenders, offenders.size(),
                    hint);
        }
    }
}

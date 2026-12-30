package com.kronos.benchmark.worker.result;

import java.util.List;

/** The fixed part of a check. */
public record CheckRule(String id, CheckGroup group, String description, String expected, EvidenceSource evidence) {

    /** Fails when there is at least one offender. */
    public Check judge(String actual, List<String> offenders, String hint) {
        return result(offenders.isEmpty() ? CheckStatus.PASS : CheckStatus.FAIL, actual, offenders,
                offenders.isEmpty() ? null : hint);
    }

    /**
     * A proven offender always fails the rule. Without one, offenders that missing evidence could explain leave it
     * open.
     */
    public Check judge(String actual, List<String> proven, List<String> unproven, String hint) {
        return proven.isEmpty() && !unproven.isEmpty()
                ? result(CheckStatus.INCOMPLETE, actual + ". Evidence is missing to judge the rest", unproven,
                        "Complete the evidence first, see the group \"reconciliation\"")
                : judge(actual, proven, hint);
    }

    public Check result(CheckStatus status, String actual) {
        return result(status, actual, List.of(), null);
    }

    public Check result(CheckStatus status, String actual, List<String> offenders, String hint) {
        return new Check(id, group, status, description, expected, actual, evidence, offenders, offenders.size(),
                hint);
    }
}

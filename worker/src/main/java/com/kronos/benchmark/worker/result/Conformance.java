package com.kronos.benchmark.worker.result;

import java.util.List;

/**
 * Whether the business APIs check the login of a user. Reported apart from the verdict of the run, because it is no
 * confirmed requirement of the benchmark.
 *
 * @param status  FAIL, INCOMPLETE, PASS or NOT_APPLICABLE: the worst of the checks
 * @param cleanup of the test data of these requests, or null when none was needed
 */
public record Conformance(CheckStatus status, List<Check> checks, CleanupResult cleanup) {

    public Conformance {
        checks = List.copyOf(checks);
    }

    public static Conformance of(List<Check> checks, CleanupResult cleanup) {
        List<CheckStatus> found = checks.stream().map(Check::status).toList();
        CheckStatus status = found.contains(CheckStatus.FAIL) ? CheckStatus.FAIL
                : found.contains(CheckStatus.INCOMPLETE) ? CheckStatus.INCOMPLETE
                : found.contains(CheckStatus.PASS) ? CheckStatus.PASS : CheckStatus.NOT_APPLICABLE;
        return new Conformance(status, checks, cleanup);
    }
}

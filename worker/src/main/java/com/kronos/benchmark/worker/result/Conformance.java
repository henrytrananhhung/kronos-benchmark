package com.kronos.benchmark.worker.result;

import com.kronos.benchmark.worker.result.Check.Status;
import java.util.List;

/**
 * Whether the business APIs check the login of a user. Reported apart from the verdict of the run, because it is no
 * confirmed requirement of the benchmark.
 *
 * @param status  FAIL, INCOMPLETE, PASS or NOT_APPLICABLE: the worst of the checks
 * @param cleanup of the test data of these requests, or null when none was needed
 */
public record Conformance(Status status, List<Check> checks, CleanupResult cleanup) {

    public Conformance {
        checks = List.copyOf(checks);
    }

    public static Conformance of(List<Check> checks, CleanupResult cleanup) {
        List<Status> found = checks.stream().map(Check::status).toList();
        Status status = found.contains(Status.FAIL) ? Status.FAIL
                : found.contains(Status.INCOMPLETE) ? Status.INCOMPLETE
                : found.contains(Status.PASS) ? Status.PASS : Status.NOT_APPLICABLE;
        return new Conformance(status, checks, cleanup);
    }
}

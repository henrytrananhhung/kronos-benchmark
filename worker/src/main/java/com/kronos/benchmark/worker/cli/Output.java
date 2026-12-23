package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.Latency;
import com.kronos.benchmark.worker.result.Matching;
import com.kronos.benchmark.worker.result.RunResult;
import java.io.PrintWriter;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Short text output. The complete result is in result.json. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class Output {

    private static final int SHOWN_OFFENDERS = 3;

    static String describe(ValidationIssue issue) {
        return (issue.isError() ? "ERROR   " : "WARNING ")
                + (issue.location().isEmpty() ? "" : issue.location() + ": ") + issue.message()
                + (issue.hint() == null ? "" : ". " + issue.hint());
    }

    static void print(RunResult result, PrintWriter out) {
        out.println();
        out.println("Run " + result.runId() + " of " + result.application().name());
        result.executions().forEach(execution -> print(execution, out));
        if (result.conformance() != null) {
            out.println();
            out.println("Login check, not part of the result: " + result.conformance().status());
            result.conformance().checks().forEach(check -> print(check, out));
        }
        result.problems().forEach(problem -> out.println("Problem: " + problem));
        out.println();
        out.println("RESULT: " + result.verdict() + (result.cancelled() ? " (cancelled)" : "")
                + (result.provisional() ? ", provisional because some limits are not approved yet" : ""));
    }

    private static void print(ExecutionResult execution, PrintWriter out) {
        out.println();
        out.println(execution.workload().id() + ": " + execution.verdict());
        if (execution.metrics() != null) {
            Latency latency = execution.metrics().total().latency();
            out.println(String.format(Locale.ROOT, "  %d of %d operations sent, %s", execution.metrics().submitted(),
                    execution.metrics().scheduled(), execution.metrics().total().outcomes()));
            out.println(String.format(Locale.ROOT, "  Answer time p50 %s ms, p95 %s ms, p99 %s ms", latency.p50(),
                    latency.p95(), latency.p99()));
        }
        if (execution.matching() != null) {
            out.println("  Reservations matched: " + describe(execution.matching().reservations()));
            out.println("  Deposits matched:     " + describe(execution.matching().deposits()));
        }
        execution.checks().forEach(check -> print(check, out));
        execution.notes().forEach(note -> out.println("  Note: " + note));
    }

    private static void print(Check check, PrintWriter out) {
        out.println(String.format(Locale.ROOT, "  %-14s %-38s %s", check.status(), check.id(), check.actual()));
        check.offenders().stream().limit(SHOWN_OFFENDERS).forEach(offender -> out.println("      " + offender));
        if (check.offenderCount() > SHOWN_OFFENDERS) {
            out.println("      ... " + (check.offenderCount() - SHOWN_OFFENDERS) + " more");
        }
    }

    private static String describe(Matching matching) {
        return matching.byId() + " by ID, " + matching.byRequest() + " by request (inferred), "
                + matching.ambiguous() + " ambiguous, " + matching.missing() + " missing";
    }
}

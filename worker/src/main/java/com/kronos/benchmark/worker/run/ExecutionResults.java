package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.load.GeneratorUsage;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.Preparation;
import com.kronos.benchmark.worker.verify.VerificationFindings;
import com.kronos.benchmark.worker.verify.Verifier;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Builds the result of one execution, in a running benchmark and when a dead one is completed. The cleanup is reported
 * apart from the verdict (decision 100): it says whether test data is left, not how the application performed.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ExecutionResults {

    /** The check that results before decision 100 had. A new result never contains it. */
    static final String OLD_CLEANUP_CHECK = "cleanup.confirmed";
    private static final CleanupResult OPEN = new CleanupResult(false, "The cleanup was not finished");

    /**
     * @param findings null when the verification was not reached
     * @param timing   null when k6 was never started
     */
    static ExecutionResult beforeCleanup(Workload workload, String batchId, VerificationFindings findings,
            Preparation preparation, GeneratorUsage generator, LoadTiming timing, List<String> notes) {
        ExecutionResult result = new ExecutionResult(workload, workload.planned(), batchId, Verdict.INCOMPLETE,
                findings == null ? null : findings.metrics(), findings == null ? null : findings.matching(),
                findings == null ? List.of() : findings.checks(), preparation, generator, OPEN, notes,
                findings == null ? null : Verifier.correctness(findings.checks()), timing);
        return withCleanup(result, OPEN);
    }

    /** For a worker that died before it had saved anything about this execution. */
    static ExecutionResult unfinished(Workload workload, String batchId) {
        return beforeCleanup(workload, batchId, null, null, null, null,
                List.of("The worker ended before the test was finished"));
    }

    /** Adds how the cleanup ended, and decides the verdict from the checks of the benchmark alone. */
    static ExecutionResult withCleanup(ExecutionResult result, CleanupResult cleanup) {
        // An execution saved by an older worker before its cleanup may still carry the old check.
        List<Check> checks = result.checks().stream().filter(check -> !check.id().equals(OLD_CLEANUP_CHECK)).toList();
        // Without a verification there is nothing to judge.
        Verdict verdict = result.metrics() == null ? Verdict.INCOMPLETE : Verifier.verdict(checks);
        // A result saved by an older worker has no planned counts; the workload knows them.
        OperationCounts planned = result.planned() == null ? result.workload().planned() : result.planned();
        // Executions saved by an older worker stay without a verdict of their own for correctness.
        Verdict correctness = result.metrics() == null || result.correctness() == null ? null
                : Verifier.correctness(checks);
        return result.withPlanned(planned).withVerdict(verdict).withChecks(checks).withCleanup(cleanup)
                .withCorrectness(correctness);
    }
}

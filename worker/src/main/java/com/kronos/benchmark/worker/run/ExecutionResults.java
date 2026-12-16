package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.EvidenceSource;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.GeneratorUsage;
import com.kronos.benchmark.worker.result.Preparation;
import com.kronos.benchmark.worker.verify.Verifier;
import java.util.List;
import java.util.stream.Stream;

/** Builds the result of one execution, in a running benchmark and when a dead one is completed. */
final class ExecutionResults {

    private static final Check.Rule CLEANED = new Check.Rule("cleanup.confirmed", CheckGroup.CLEANUP,
            "The test data was removed", "Cleanup answers CLEAN, and the audit shows nothing",
            EvidenceSource.PARTICIPANT_REPORTED);
    private static final CleanupResult OPEN = new CleanupResult(false, "The cleanup was not finished");

    private ExecutionResults() {
    }

    /** @param findings null when the verification was not reached */
    static ExecutionResult beforeCleanup(Workload workload, String batchId, Verifier.Findings findings,
            Preparation preparation, GeneratorUsage generator, List<String> notes) {
        ExecutionResult result = new ExecutionResult(workload, workload.planned(), batchId, Verdict.INCOMPLETE,
                findings == null ? null : findings.metrics(), findings == null ? null : findings.matching(),
                findings == null ? List.of() : findings.checks(), preparation, generator, OPEN, notes);
        return withCleanup(result, OPEN);
    }

    /** For a worker that died before it had saved anything about this execution. */
    static ExecutionResult unfinished(Workload workload, String batchId) {
        return beforeCleanup(workload, batchId, null, null, null,
                List.of("The worker ended before the test was finished"));
    }

    /** Adds how the cleanup ended, and decides the verdict again. */
    static ExecutionResult withCleanup(ExecutionResult result, CleanupResult cleanup) {
        Check cleaned =
                CLEANED.result(cleanup.confirmed() ? Check.Status.PASS : Check.Status.INCOMPLETE, cleanup.detail());
        List<Check> checks = Stream.concat(
                result.checks().stream().filter(check -> !check.id().equals(CLEANED.id())), Stream.of(cleaned)).toList();
        // Without a verification, a successful cleanup alone must not look like a PASS.
        Verdict verdict = result.metrics() == null ? Verdict.INCOMPLETE : Verifier.verdict(checks);
        // A result saved by an older worker has no planned counts; the workload knows them.
        OperationCounts planned = result.planned() == null ? result.workload().planned() : result.planned();
        return new ExecutionResult(result.workload(), planned, result.batchId(), verdict, result.metrics(),
                result.matching(),
                checks, result.preparation(), result.generator(), cleanup, result.notes());
    }
}

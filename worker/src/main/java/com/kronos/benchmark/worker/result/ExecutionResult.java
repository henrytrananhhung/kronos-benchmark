package com.kronos.benchmark.worker.result;

import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import java.util.List;

/** Result of one workload. Parts that were not reached are null. */
public record ExecutionResult(
        Workload workload,
        OperationCounts planned,
        String batchId,
        Verdict verdict,
        Metrics metrics,
        Matching.Summary matching,
        List<Check> checks,
        Preparation preparation,
        GeneratorUsage generator,
        CleanupResult cleanup,
        List<String> notes) {

    public ExecutionResult {
        checks = List.copyOf(checks);
        notes = List.copyOf(notes);
    }
}

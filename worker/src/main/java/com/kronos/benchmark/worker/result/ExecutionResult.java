package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import java.util.List;

/**
 * Result of one workload. Parts that were not reached are null.
 *
 * @param verdict     of the execution: business correctness, and whether Kronos delivered the load
 * @param correctness the verdict of the business rules alone: reservations, money and the audit. Missing in results
 *                    written before benchmark definition version 3, and while nothing was verified
 * @param timing      when the load ran. Missing in results written before Phase 7, Checkpoint C, and when k6 was
 *                    never started
 */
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
        List<String> notes,
        @JsonInclude(JsonInclude.Include.NON_NULL) Verdict correctness,
        @JsonInclude(JsonInclude.Include.NON_NULL) LoadTiming timing) {

    public ExecutionResult {
        checks = List.copyOf(checks);
        notes = List.copyOf(notes);
    }
}

package com.kronos.benchmark.worker.result;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration.Application;
import com.kronos.benchmark.core.model.run.BenchmarkDefinition;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.worker.model.Limits;
import java.time.Instant;
import java.util.List;

/**
 * Content of result.json, the authoritative result.
 *
 * @param benchmark copied from the run specification. Null only in results written before it was recorded
 */
public record RunResult(
        String schemaVersion,
        BenchmarkDefinition benchmark,
        String runId,
        Application application,
        Preset preset,
        Instant startedAt,
        Instant finishedAt,
        Verdict verdict,
        boolean provisional,
        List<String> provisionalReasons,
        boolean cancelled,
        Limits limits,
        List<ExecutionResult> executions,
        List<String> problems) {

    public RunResult {
        provisionalReasons = List.copyOf(provisionalReasons);
        executions = List.copyOf(executions);
        problems = List.copyOf(problems);
    }
}

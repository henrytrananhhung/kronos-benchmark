package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration.Application;
import com.kronos.benchmark.core.model.run.BenchmarkDefinition;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.worker.model.Limits;
import java.time.Instant;
import java.util.List;
import lombok.With;

/**
 * Content of result.json, the authoritative result.
 *
 * @param benchmark   copied from the run specification. Null only in results written before it was recorded
 * @param conformance whether the APIs check the login. Not part of the verdict. Null when it was not reached, and in
 *                    results written before Phase 5
 */
public record RunResult(
        String schemaVersion,
        BenchmarkDefinition benchmark,
        String runId,
        Application application,
        Preset preset,
        Instant startedAt,
        Instant finishedAt,
        @With Verdict verdict,
        boolean provisional,
        List<String> provisionalReasons,
        boolean cancelled,
        Limits limits,
        @With List<ExecutionResult> executions,
        @With List<String> problems,
        @JsonInclude(JsonInclude.Include.NON_NULL) Conformance conformance) {

    public RunResult {
        provisionalReasons = List.copyOf(provisionalReasons);
        executions = List.copyOf(executions);
        problems = List.copyOf(problems);
    }
}

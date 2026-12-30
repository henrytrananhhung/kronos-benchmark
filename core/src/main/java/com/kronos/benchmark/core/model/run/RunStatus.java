package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * Content of status.json: where the run is at the moment.
 *
 * @param detail why a run was not started, otherwise null
 */
public record RunStatus(
        String schemaVersion,
        String runId,
        RunState state,
        RunStage stage,
        String executionId,
        int executionNumber,
        int executionCount,
        Instant updatedAt,
        Verdict verdict,
        @JsonInclude(JsonInclude.Include.NON_NULL) String detail) {

    public static RunStatus notStarted(String runId, Instant now, String detail) {
        return new RunStatus("1", runId, RunState.NOT_STARTED, RunStage.VALIDATE, null, 0, 0, now, null, detail);
    }
}

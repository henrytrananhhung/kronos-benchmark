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
        State state,
        Stage stage,
        String executionId,
        int executionNumber,
        int executionCount,
        Instant updatedAt,
        Verdict verdict,
        @JsonInclude(JsonInclude.Include.NON_NULL) String detail) {

    public enum State {
        RUNNING,
        FINISHED,
        /** Refused or cancelled before anything was sent. Such a run has no result. */
        NOT_STARTED
    }

    public enum Stage {
        VALIDATE,
        SEED,
        PREPARE,
        EXECUTE,
        AUDIT,
        VERIFY,
        CLEANUP,
        PUBLISH
    }

    public static RunStatus notStarted(String runId, Instant now, String detail) {
        return new RunStatus("1", runId, State.NOT_STARTED, Stage.VALIDATE, null, 0, 0, now, null, detail);
    }
}

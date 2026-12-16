package com.kronos.benchmark.worker.model;

import java.time.Instant;

/** Content of status.json: where the run is at the moment. */
public record RunStatus(
        String schemaVersion,
        String runId,
        State state,
        Stage stage,
        String executionId,
        int executionNumber,
        int executionCount,
        Instant updatedAt,
        Verdict verdict) {

    public enum State {
        RUNNING,
        FINISHED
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
}

package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * A benchmark that the portal asks the worker to run. It contains no credentials.
 *
 * @param cleanUpFirst batches with kept test data that the user agreed to remove before this run starts. The run starts
 *                     only when all of them are confirmed clean. Empty when none
 * @param evidence     what the portal decided about infrastructure evidence at the start, or null for requests from
 *                     before decision 108
 */
public record RunRequest(
        String schemaVersion,
        String runId,
        Instant requestedAt,
        Preset preset,
        RunOptions options,
        JsonNode configuration,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> cleanUpFirst,
        @JsonInclude(JsonInclude.Include.NON_NULL) Evidence evidence) {

    /**
     * @param required whether the run needs infrastructure evidence. Then the worker starts it only when the monitor has
     *                 just confirmed that it can read everything
     */
    public record Evidence(boolean required) {
    }

    public RunRequest {
        cleanUpFirst = cleanUpFirst == null ? List.of() : List.copyOf(cleanUpFirst);
    }

    public RunRequest(
            String schemaVersion, String runId, Instant requestedAt, Preset preset, RunOptions options,
            JsonNode configuration, List<String> cleanUpFirst) {
        this(schemaVersion, runId, requestedAt, preset, options, configuration, cleanUpFirst, null);
    }

    public RunRequest(
            String schemaVersion, String runId, Instant requestedAt, Preset preset, RunOptions options,
            JsonNode configuration) {
        this(schemaVersion, runId, requestedAt, preset, options, configuration, List.of(), null);
    }

    public boolean evidenceRequired() {
        return evidence != null && evidence.required();
    }
}

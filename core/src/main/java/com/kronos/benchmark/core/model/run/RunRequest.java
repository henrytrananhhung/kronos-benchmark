package com.kronos.benchmark.core.model.run;

import java.time.Instant;
import tools.jackson.databind.JsonNode;

/** A benchmark that the portal asks the worker to run. It contains no credentials. */
public record RunRequest(
        String schemaVersion,
        String runId,
        Instant requestedAt,
        Preset preset,
        RunOptions options,
        JsonNode configuration) {
}

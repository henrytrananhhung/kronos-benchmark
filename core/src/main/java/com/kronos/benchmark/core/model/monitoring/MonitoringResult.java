package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * Everything that the monitor has collected for one run. Only the monitor writes it.
 *
 * @param token         of the request it answers
 * @param attempts      how often Google was asked for the measurements
 * @param nextAttemptAt when the monitor tries again, or null
 * @param finished      whether nothing more will come for this request
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MonitoringResult(
        String schemaVersion, String runId, String token, int attempts, Instant nextAttemptAt, boolean finished,
        Instant updatedAt, List<ResourceResult> resources) {

    public MonitoringResult {
        resources = List.copyOf(resources);
    }
}

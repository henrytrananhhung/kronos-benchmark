package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import lombok.With;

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
        String schemaVersion, String runId, String token, @With int attempts, @With Instant nextAttemptAt,
        @With boolean finished, @With Instant updatedAt, @With List<ResourceResult> resources) {

    public MonitoringResult {
        resources = List.copyOf(resources);
    }
}

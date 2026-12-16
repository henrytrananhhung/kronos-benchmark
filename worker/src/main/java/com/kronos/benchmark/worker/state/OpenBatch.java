package com.kronos.benchmark.worker.state;

import com.kronos.benchmark.core.model.run.Workload;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

/**
 * A batch whose test data may still exist. Written before seeding, removed after confirmed cleanup.
 *
 * @param configuration the configuration of that run, so that recovery goes to the same address
 */
public record OpenBatch(
        String batchId, String runId, String applicationId, Workload workload, Instant createdAt,
        JsonNode configuration) {
}

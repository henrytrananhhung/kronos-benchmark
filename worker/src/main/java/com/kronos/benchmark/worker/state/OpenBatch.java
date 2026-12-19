package com.kronos.benchmark.worker.state;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.run.Workload;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

/**
 * A batch whose test data may still exist. Written before seeding, removed after confirmed cleanup.
 *
 * @param configuration the configuration of that run, so that recovery goes to the same address
 * @param retained      kept on purpose after the last execution. Only an explicit request of a person removes it, never
 *                      the automatic recovery. Missing in older markers, which means false
 * @param problem       why the last attempt to clean it up failed, or null
 * @param problemAt     when that attempt ended, or null
 */
public record OpenBatch(
        String batchId, String runId, String applicationId, Workload workload, Instant createdAt,
        JsonNode configuration,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) Boolean retained,
        @JsonInclude(JsonInclude.Include.NON_NULL) String problem,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant problemAt) {

    public OpenBatch {
        retained = Boolean.TRUE.equals(retained);
    }

    public OpenBatch(String batchId, String runId, String applicationId, Workload workload, Instant createdAt,
            JsonNode configuration) {
        this(batchId, runId, applicationId, workload, createdAt, configuration, false, null, null);
    }

    /** The address of the application at the time the batch was created. */
    public String baseUrl() {
        return configuration.at("/application/baseUrl").asString();
    }

    OpenBatch kept() {
        return new OpenBatch(batchId, runId, applicationId, workload, createdAt, configuration, true, null, null);
    }

    OpenBatch failed(String reason, Instant at) {
        return new OpenBatch(batchId, runId, applicationId, workload, createdAt, configuration, retained, reason, at);
    }
}

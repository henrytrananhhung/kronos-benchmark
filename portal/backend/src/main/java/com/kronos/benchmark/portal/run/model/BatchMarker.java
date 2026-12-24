package com.kronos.benchmark.portal.run.model;

import java.time.Instant;

/**
 * What the worker's marker says about a batch whose test data may still exist.
 *
 * @param baseUrl   the address of the application when the batch was created
 * @param retained  kept on purpose after the last execution, until a person asks for its cleanup
 * @param problem   why the last cleanup failed, or null
 * @param problemAt when that cleanup ended, or null
 */
public record BatchMarker(
        String batchId, String runId, String applicationId, String baseUrl, boolean retained, String problem,
        Instant problemAt) {
}

package com.kronos.benchmark.portal.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * Test data of one run that is still in the application, with the target it was created at. The address and the
 * application come from the configuration of that run, not from the configuration of today.
 *
 * @param state     KEPT, CLEANING, FAILED or LEFTOVER
 * @param problem   why the last cleanup failed, or null
 * @param problemAt when that cleanup ended, or null
 */
public record PendingCleanup(
        String runId, String applicationId, String baseUrl, List<String> batchIds, CleanupState state, String problem,
        Instant problemAt) {
}

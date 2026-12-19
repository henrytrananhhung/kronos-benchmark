package com.kronos.benchmark.portal.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * @param available           whether a worker waits for requests
 * @param activeRunId         the run in progress, also one of the command line, or null
 * @param blockedApplications applications whose earlier test data is not removed yet
 * @param seenAt              the last sign of life of a worker, or null
 * @param pendingCleanups     test data of finished runs that is still in the applications
 */
public record WorkerResponse(
        boolean available, String activeRunId, List<String> blockedApplications, Instant seenAt,
        List<PendingCleanup> pendingCleanups) {
}

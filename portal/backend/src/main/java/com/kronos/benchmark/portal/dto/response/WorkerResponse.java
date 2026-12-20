package com.kronos.benchmark.portal.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * @param available           whether a worker waits for requests
 * @param busy                whether a benchmark is waiting or running, of whoever it is
 * @param activeRunId         the run in progress, also one of the command line. Null when there is none or when the person
 *                            asking may not see it
 * @param blockedApplications applications whose earlier test data is not removed yet. Only what the person asking may see,
 *                            as in pendingCleanups
 * @param seenAt              the last sign of life of a worker, or null
 * @param pendingCleanups     test data of finished runs that is still in the applications
 */
public record WorkerResponse(
        boolean available, boolean busy, String activeRunId, List<String> blockedApplications, Instant seenAt,
        List<PendingCleanup> pendingCleanups) {
}

package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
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
 * @param busyWith            the run that keeps Kronos busy, waiting or running. Only for who may run its application or
 *                            follow the run; null for everybody else, who learns only that Kronos is busy
 */
public record WorkerResponse(
        boolean available, boolean busy, String activeRunId, List<String> blockedApplications, Instant seenAt,
        List<PendingCleanup> pendingCleanups, BusyWith busyWith) {

    /**
     * @param yours           whether the person asking started it
     * @param startedBy       who started it. Only for the owner of the application and administrators
     * @param stage           what the worker does now, or null while the run waits
     * @param executionNumber the current execution, from 1, or 0 before the first one
     */
    public record BusyWith(
            String runId, String applicationId, String applicationName, Preset preset, Instant requestedAt,
            boolean queued, boolean yours, String startedBy, String stage, int executionNumber, int executionCount) {
    }
}

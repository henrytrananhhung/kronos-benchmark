package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.RunStatus.Stage;
import java.time.Instant;
import lombok.Builder;

/**
 * Where a run is at the moment. Only what the worker has written; nothing is estimated beyond the planned load time.
 *
 * @param updatedAt          when the current stage began. The worker writes its status only when the stage changes
 * @param workerResponds     false when the worker of a running benchmark shows no sign of life
 * @param cancelRequested    whether the worker was asked to stop
 * @param cancellable        whether this person may stop the run now. False for runs of the command line, which are
 *                           stopped there
 * @param detail             why the run was not started
 * @param liveness           RUNNING, WAITING or DISCONNECTED while the run is active, otherwise null
 * @param workerSeenAt       the last sign of life of the worker, or null
 * @param plannedLoadSeconds warm-up and measured time of the current execution, 0 before the worker has planned
 * @param plannedLoadTotal   the same for all executions together
 * @param plannedLoadEndAt   when the load of the current execution should end, only during the load
 * @param settlementSeconds  how long the audit waits at most for the application to settle, or null
 * @param pendingCleanup     test data of this run that is still in the application, for who may clean it up; or null
 */
@Builder
public record RunProgress(
        RunSummary run, Stage stage, String executionId, int executionNumber, int executionCount, Instant updatedAt,
        boolean workerResponds, boolean cancelRequested, boolean cancellable, String detail, Liveness liveness,
        Instant workerSeenAt, int plannedLoadSeconds, int plannedLoadTotal, Instant plannedLoadEndAt,
        Integer settlementSeconds, PendingCleanup pendingCleanup) {

    public enum Liveness {
        /** The worker is alive and works on the run. Runs of the command line show only their status file. */
        RUNNING,
        /** The request waits for the worker. */
        WAITING,
        /** No sign of life of the worker for a while. */
        DISCONNECTED
    }
}

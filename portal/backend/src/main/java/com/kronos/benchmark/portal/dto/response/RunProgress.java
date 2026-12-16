package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.RunStatus.Stage;
import java.time.Instant;

/**
 * Where a run is at the moment.
 *
 * @param workerResponds  false when the worker of a running benchmark shows no sign of life
 * @param cancelRequested whether the worker was asked to stop
 * @param cancellable     false for runs of the command line, which are stopped there
 * @param detail          why the run was not started
 */
public record RunProgress(
        RunSummary run, Stage stage, String executionId, int executionNumber, int executionCount, Instant updatedAt,
        boolean workerResponds, boolean cancelRequested, boolean cancellable, String detail) {
}

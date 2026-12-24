package com.kronos.benchmark.portal.workload.dto;

import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.Workloads;

/**
 * The numbers the Run Benchmark page shows before anything is chosen. Official requirements, recommended settings and
 * limits of the runner are kept apart, because only the first are rules of the benchmark.
 *
 * @param trial  the fixed integration trial
 * @param custom what a custom benchmark uses for an empty field
 */
public record WorkloadSettings(
        Official official, Recommended recommended, Workloads.RunnerLimits limits, WorkloadPreview.Execution trial,
        Custom custom) {

    /** Required for an official result. */
    public record Official(
            int raceUsers, int spaces, int ratePerSecond, int durationSeconds, int operationsPerExecution,
            int sustainedUsers, int minPreAllocatedVUs, int minReservePercent) {
    }

    /** Defaults of the official sustained benchmark. Not required. */
    public record Recommended(int executions, int preAllocatedVUs, int maxVUs, OperationMix mix) {
    }

    public record Custom(int users, int ratePerSecond, int durationSeconds, int raceUsers, OperationMix mix) {
    }
}

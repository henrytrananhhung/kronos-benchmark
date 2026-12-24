package com.kronos.benchmark.portal.workload.dto;

import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Workload;
import java.util.List;

/**
 * The executions of a benchmark exactly as the worker will plan them. The page shows these numbers and calculates
 * none of them.
 *
 * @param scheduledOperations measured operations of all executions together
 * @param planned             measured operations of each kind, of all executions together
 */
public record WorkloadPreview(
        Preset preset, Preset.Category category, boolean official, List<Execution> executions,
        int scheduledOperations, OperationCounts planned) {

    /**
     * @param warmUpOperations reads of the parking spaces before the measured part. They are not measured
     */
    public record Execution(
            String id, Workload.Type type, int users, int spaces, Integer ratePerSecond, Integer durationSeconds,
            int preAllocatedVUs, int maxVUs, OperationMix mix, int scheduledOperations, OperationCounts planned,
            int warmUpSeconds, int warmUpOperations) {
    }
}

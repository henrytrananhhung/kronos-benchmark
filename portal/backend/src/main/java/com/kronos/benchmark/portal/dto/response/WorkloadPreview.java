package com.kronos.benchmark.portal.dto.response;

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

        public static Execution of(Workload workload) {
            return new Execution(workload.id(), workload.type(), workload.users(), workload.spaces(),
                    workload.ratePerSecond(), workload.durationSeconds(), workload.preAllocatedVUs(),
                    workload.maxVUs(), workload.mix(), workload.scheduledOperations(), workload.planned(),
                    workload.warmUpSeconds(), workload.warmUpOperations());
        }
    }

    public static WorkloadPreview of(Preset preset, List<Workload> workloads) {
        List<Execution> executions = workloads.stream().map(Execution::of).toList();
        int reserve = 0;
        int spaces = 0;
        int deposit = 0;
        for (Execution execution : executions) {
            reserve += execution.planned().reserve();
            spaces += execution.planned().spaces();
            deposit += execution.planned().deposit();
        }
        return new WorkloadPreview(preset, preset.category(), preset.isOfficial(), executions,
                executions.stream().mapToInt(Execution::scheduledOperations).sum(),
                new OperationCounts(reserve, spaces, deposit));
    }
}

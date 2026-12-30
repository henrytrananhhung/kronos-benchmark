package com.kronos.benchmark.portal.dto.workload;

import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.WorkloadType;

/**
 * One execution exactly as the worker will plan it.
 *
 * @param warmUpOperations reads of the parking spaces before the measured part. They are not measured
 */
public record WorkloadExecution(
        String id, WorkloadType type, int users, int spaces, Integer ratePerSecond, Integer durationSeconds,
        int preAllocatedVUs, int maxVUs, OperationMix mix, int scheduledOperations, OperationCounts planned,
        int warmUpSeconds, int warmUpOperations) {
}

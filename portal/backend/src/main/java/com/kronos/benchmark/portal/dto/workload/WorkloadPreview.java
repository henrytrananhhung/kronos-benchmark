package com.kronos.benchmark.portal.dto.workload;

import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.PresetCategory;
import java.util.List;

/**
 * The executions of a benchmark exactly as the worker will plan them. The page shows these numbers and calculates
 * none of them.
 *
 * @param scheduledOperations measured operations of all executions together
 * @param planned             measured operations of each kind, of all executions together
 */
public record WorkloadPreview(
        Preset preset, PresetCategory category, boolean official, List<WorkloadExecution> executions,
        int scheduledOperations, OperationCounts planned) {
}

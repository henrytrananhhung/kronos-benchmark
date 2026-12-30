package com.kronos.benchmark.portal.mapper;

import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.portal.dto.workload.WorkloadExecution;
import com.kronos.benchmark.portal.dto.workload.WorkloadOptions;
import com.kronos.benchmark.portal.dto.workload.WorkloadPreview;
import java.util.List;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValueMappingStrategy;

/** Workloads and their options between the browser and the code that the worker plans with. */
@Mapper(config = MappingRules.class)
public interface WorkloadMapper {

    /** Without options, every option is null, which means the defaults. */
    @BeanMapping(nullValueMappingStrategy = NullValueMappingStrategy.RETURN_DEFAULT)
    RunOptions toRunOptions(WorkloadOptions options);

    default WorkloadPreview toPreview(Preset preset, List<Workload> workloads) {
        List<WorkloadExecution> executions = toExecutions(workloads);
        return new WorkloadPreview(preset, preset.category(), preset.isOfficial(), executions,
                executions.stream().mapToInt(WorkloadExecution::scheduledOperations).sum(),
                OperationCounts.sum(executions.stream().map(WorkloadExecution::planned).toList()));
    }

    List<WorkloadExecution> toExecutions(List<Workload> workloads);

    /** The numbers that a workload calculates from its parts are no parts themselves, so they are named here. */
    @Mapping(target = "scheduledOperations", expression = "java(workload.scheduledOperations())")
    @Mapping(target = "planned", expression = "java(workload.planned())")
    @Mapping(target = "warmUpOperations", expression = "java(workload.warmUpOperations())")
    WorkloadExecution toExecution(Workload workload);
}

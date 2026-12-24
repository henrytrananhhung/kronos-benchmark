package com.kronos.benchmark.portal.workload.service;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.portal.common.exception.PortalException;
import com.kronos.benchmark.portal.workload.dto.WorkloadPreview;
import com.kronos.benchmark.portal.workload.dto.WorkloadRequest;
import com.kronos.benchmark.portal.workload.dto.WorkloadSettings;
import com.kronos.benchmark.portal.workload.mapper.WorkloadMapper;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Shows workloads with the code the worker plans them with, so that the page never calculates them itself. */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WorkloadService {

    private final WorkloadMapper mapper;

    public WorkloadSettings settings() {
        Workload sustained = Workloads.of(Preset.SUSTAINED, RunOptions.DEFAULTS).getFirst();
        return new WorkloadSettings(
                new WorkloadSettings.Official(ParkingBenchmark.RACE_USERS, ParkingBenchmark.SPACES,
                        ParkingBenchmark.SUSTAINED_RATE, ParkingBenchmark.SUSTAINED_SECONDS,
                        sustained.scheduledOperations(), ParkingBenchmark.SUSTAINED_USERS,
                        ParkingBenchmark.MIN_PRE_ALLOCATED_VUS, ParkingBenchmark.MIN_RESERVE_PERCENT),
                new WorkloadSettings.Recommended(Workloads.RECOMMENDED_EXECUTIONS, sustained.preAllocatedVUs(),
                        sustained.maxVUs(), Workloads.RECOMMENDED_MIX),
                Workloads.LIMITS,
                mapper.toExecution(Workloads.trial()),
                new WorkloadSettings.Custom(Workloads.CUSTOM_USERS, Workloads.CUSTOM_RATE, Workloads.CUSTOM_SECONDS,
                        Workloads.CUSTOM_RACE_USERS, ParkingBenchmark.STANDARD_MIX));
    }

    /** The executions of a preset with these options, or INVALID_OPTIONS with the reason. */
    public WorkloadPreview preview(WorkloadRequest request) {
        return mapper.toPreview(request.preset(), plan(request.preset(), mapper.toRunOptions(request.options())));
    }

    static List<Workload> plan(Preset preset, RunOptions options) {
        try {
            return Workloads.of(preset, options);
        } catch (InvalidOptionsException e) {
            throw PortalException.invalid("INVALID_OPTIONS", e.getMessage());
        }
    }
}

package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.portal.dto.response.WorkloadPreview;
import com.kronos.benchmark.portal.dto.response.WorkloadSettings;
import com.kronos.benchmark.portal.exception.PortalException;
import java.util.List;
import org.springframework.stereotype.Service;

/** Shows workloads with the code the worker plans them with, so that the page never calculates them itself. */
@Service
public class WorkloadService {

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
                WorkloadPreview.Execution.of(Workloads.trial()),
                new WorkloadSettings.Custom(Workloads.CUSTOM_USERS, Workloads.CUSTOM_RATE, Workloads.CUSTOM_SECONDS,
                        Workloads.CUSTOM_RACE_USERS, OperationMix.STANDARD));
    }

    /** The executions of a preset with these options, or INVALID_OPTIONS with the reason. */
    public WorkloadPreview preview(Preset preset, RunOptions options) {
        return WorkloadPreview.of(preset, plan(preset, options));
    }

    static List<Workload> plan(Preset preset, RunOptions options) {
        try {
            return Workloads.of(preset, options);
        } catch (InvalidOptionsException e) {
            throw PortalException.invalid("INVALID_OPTIONS", e.getMessage());
        }
    }
}

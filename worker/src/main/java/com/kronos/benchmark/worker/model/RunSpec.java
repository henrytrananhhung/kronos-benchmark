package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.model.run.BenchmarkDefinition;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Workload;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * What was requested, without credentials. Written to run-spec.json before anything else happens.
 *
 * @param benchmark files written before this was recorded have none. They all belong to the first version of the
 *                  parking benchmark, which was the only one at that time
 */
public record RunSpec(
        String schemaVersion,
        BenchmarkDefinition benchmark,
        String runId,
        Instant createdAt,
        Preset preset,
        long randomSeed,
        long openingBalanceMinor,
        Limits limits,
        List<Workload> workloads,
        JsonNode configuration) {

    /** The meaning of older files. It stays the same when the parking benchmark gets a new version. */
    private static final BenchmarkDefinition NOT_RECORDED = new BenchmarkDefinition("parking-reservation", "1");

    public RunSpec {
        if (benchmark == null) {
            benchmark = NOT_RECORDED;
        }
        workloads = List.copyOf(workloads);
    }

    public String batchId(Workload workload) {
        return runId + "-" + workload.id();
    }
}

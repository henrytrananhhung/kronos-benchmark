package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Workload;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** What was requested, without credentials. Written to run-spec.json before anything else happens. */
public record RunSpec(
        String schemaVersion,
        String runId,
        Instant createdAt,
        Preset preset,
        long randomSeed,
        long openingBalanceMinor,
        Limits limits,
        List<Workload> workloads,
        JsonNode configuration) {

    public RunSpec {
        workloads = List.copyOf(workloads);
    }

    public String batchId(Workload workload) {
        return runId + "-" + workload.id();
    }
}

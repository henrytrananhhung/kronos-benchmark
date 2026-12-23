package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Objects;
import lombok.With;

/**
 * What was collected about one resource.
 *
 * @param id                   a neutral name such as {@code cloud-run-1}, the only one that may be shown to everybody
 * @param projectId            private, like {@code name} and {@code region}. Null for the computer of Kronos
 * @param snapshots            its configuration, in the order of reading
 * @param configurationProblem why its configuration could not be read the last time, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResourceResult(
        @With String id, ResourceType type, String projectId, String name, String region,
        @With List<Snapshot> snapshots, @With MissingReason configurationProblem, @With List<ExecutionMetrics> executions) {

    public ResourceResult {
        snapshots = List.copyOf(snapshots);
        executions = List.copyOf(executions);
    }

    /** Whether both describe the same resource, so that results of an earlier try still hold. */
    public boolean isSameAs(ResourceResult other) {
        return type == other.type && Objects.equals(projectId, other.projectId)
                && Objects.equals(name, other.name) && Objects.equals(region, other.region);
    }
}

package com.kronos.benchmark.portal.run.dto;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.portal.workload.dto.WorkloadOptions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * A benchmark to start, or to show before the start. Which options a preset allows, the official rules and the limits
 * of the runner are checked by {@link com.kronos.benchmark.core.model.run.Workloads}, the same code the worker uses.
 *
 * @param cleanUpFirst batches of kept test data that the user agreed to remove before the start. Null means none
 */
public record StartRunRequest(
        @NotBlank String applicationId, @NotNull Preset preset, @Valid WorkloadOptions options, List<String> cleanUpFirst) {

    public StartRunRequest {
        cleanUpFirst = cleanUpFirst == null ? List.of() : List.copyOf(cleanUpFirst);
    }

    public StartRunRequest(String applicationId, Preset preset, WorkloadOptions options) {
        this(applicationId, preset, options, List.of());
    }
}

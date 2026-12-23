package com.kronos.benchmark.portal.dto.request;

import com.kronos.benchmark.core.model.run.Preset;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** A workload to show before the start, with the same options as {@link StartRunRequest}. */
public record WorkloadRequest(@NotNull Preset preset, @Valid StartRunRequest.Options options) {
}

package com.kronos.benchmark.portal.workload.dto;

import com.kronos.benchmark.core.model.run.Preset;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** A workload to show before the start, with the options that a start takes. */
public record WorkloadRequest(@NotNull Preset preset, @Valid WorkloadOptions options) {
}

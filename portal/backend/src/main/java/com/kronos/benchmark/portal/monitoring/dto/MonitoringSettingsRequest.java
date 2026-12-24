package com.kronos.benchmark.portal.monitoring.dto;

import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record MonitoringSettingsRequest(@NotBlank String projectId, @NotNull List<@NotNull MonitoredResource> resources) {
}

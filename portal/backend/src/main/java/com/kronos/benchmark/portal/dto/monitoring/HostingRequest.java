package com.kronos.benchmark.portal.dto.monitoring;

import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.portal.model.monitoring.HostingLocation;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * @param platform what the application runs on, only for {@code GOOGLE_CLOUD_UNSUPPORTED}
 * @param notPart  resources of the project that do not serve this application
 */
public record HostingRequest(
        @NotNull HostingLocation where, @Size(max = 60) String platform,
        @Size(max = 50) List<@NotNull MonitoredResource> notPart) {
}

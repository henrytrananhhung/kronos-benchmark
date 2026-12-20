package com.kronos.benchmark.core.model.monitoring;

import java.time.Instant;
import java.util.List;

/** The answer to an {@link AccessCheckRequest} with the same token. */
public record AccessCheckResult(String token, Instant checkedAt, List<Entry> resources) {

    /**
     * @param configuration why the configuration cannot be read, or null when it can
     * @param metrics       why the measurements cannot be read, or null when they can
     */
    public record Entry(MonitoredResource resource, MissingReason configuration, MissingReason metrics) {
    }

    public AccessCheckResult {
        resources = List.copyOf(resources);
    }
}

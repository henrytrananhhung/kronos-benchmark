package com.kronos.benchmark.core.model.monitoring;

/**
 * Whether Kronos can read one named resource.
 *
 * @param configuration why the configuration cannot be read, or null when it can
 * @param metrics       why the measurements cannot be read, or null when they can
 */
public record ResourceAccess(MonitoredResource resource, MissingReason configuration, MissingReason metrics) {

    public boolean readable() {
        return configuration == null && metrics == null;
    }
}

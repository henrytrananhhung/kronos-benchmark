package com.kronos.benchmark.core.model.monitoring;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * A kind of infrastructure whose measurements can appear in a report. One more kind is one more entry here and one more
 * collector in the monitor; settings, requests, results and reports stay as they are.
 */
@Getter
@RequiredArgsConstructor
public enum ResourceType {
    CLOUD_RUN("Cloud Run service", 5, true, "roles/run.viewer"),
    CLOUD_SQL("Cloud SQL instance", 3, false, "roles/cloudsql.viewer"),
    /** Memorystore for Redis (decision 108). */
    REDIS("Memorystore for Redis instance", 2, true, "roles/redis.viewer"),
    /** The computer of Kronos itself. Measured for every run; nobody chooses it. */
    KRONOS_VM("Kronos load generator", 0, false, null);

    private final String label;
    /** How many an application may name. Zero: it cannot be named in settings. */
    private final int limit;
    /** Whether a region is needed to find it. */
    private final boolean regional;
    /** The predefined role of Google that lets Kronos read its configuration. */
    private final String viewerRole;
}

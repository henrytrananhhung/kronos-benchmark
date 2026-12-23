package com.kronos.benchmark.core.model.monitoring;

/**
 * A kind of infrastructure whose measurements can appear in a report. One more kind is one more entry here and one more
 * collector in the monitor; settings, requests, results and reports stay as they are.
 */
public enum ResourceType {
    CLOUD_RUN("Cloud Run service", 5, true, "roles/run.viewer"),
    CLOUD_SQL("Cloud SQL instance", 3, false, "roles/cloudsql.viewer"),
    /** Memorystore for Redis (decision 108). */
    REDIS("Memorystore for Redis instance", 2, true, "roles/redis.viewer"),
    /** The computer of Kronos itself. Measured for every run; nobody chooses it. */
    KRONOS_VM("Kronos load generator", 0, false, null);

    private final String label;
    private final int limit;
    private final boolean regional;
    private final String viewerRole;

    ResourceType(String label, int limit, boolean regional, String viewerRole) {
        this.label = label;
        this.limit = limit;
        this.regional = regional;
        this.viewerRole = viewerRole;
    }

    public String label() {
        return label;
    }

    /** How many an application may name. Zero: it cannot be named in settings. */
    public int limit() {
        return limit;
    }

    /** Whether a region is needed to find it. */
    public boolean regional() {
        return regional;
    }

    /** The predefined role of Google that lets Kronos read its configuration. */
    public String viewerRole() {
        return viewerRole;
    }
}

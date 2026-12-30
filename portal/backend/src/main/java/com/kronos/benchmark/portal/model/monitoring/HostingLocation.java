package com.kronos.benchmark.portal.model.monitoring;

/** Where an application runs. */
public enum HostingLocation {
    /** Cloud Run, with Cloud SQL and Memorystore for Redis: monitored, and required for official runs. */
    GOOGLE_CLOUD,
    /** Google Cloud, on something that Kronos cannot monitor yet: no official runs. */
    GOOGLE_CLOUD_UNSUPPORTED,
    /** No infrastructure evidence is possible; an administrator confirms it. */
    OUTSIDE_GOOGLE_CLOUD
}

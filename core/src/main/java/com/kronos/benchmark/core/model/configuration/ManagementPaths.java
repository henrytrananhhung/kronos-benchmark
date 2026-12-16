package com.kronos.benchmark.core.model.configuration;

/** Where seed, audit and cleanup are, below the base URL. A missing path means the standard one. */
public record ManagementPaths(String seed, String audit, String cleanup) {

    public static final ManagementPaths STANDARD = new ManagementPaths(null, null, null);

    public ManagementPaths {
        seed = seed == null ? "/api/seed" : seed;
        audit = audit == null ? "/api/audit" : audit;
        cleanup = cleanup == null ? "/api/cleanup" : cleanup;
    }
}

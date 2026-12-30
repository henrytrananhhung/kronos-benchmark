package com.kronos.benchmark.core.model.monitoring;

/** How the values of a {@link Metric} came about. Configured values are {@link Setting}s. */
public enum MetricKind {
    /** Measured by Google. */
    OBSERVED,
    /** A percentile from the buckets of a distribution. */
    ESTIMATED,
    /** Calculated by Kronos from observed values. */
    DERIVED
}

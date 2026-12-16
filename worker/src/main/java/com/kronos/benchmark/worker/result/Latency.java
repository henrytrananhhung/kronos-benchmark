package com.kronos.benchmark.worker.result;

import java.util.Arrays;

/** Distribution of single measurements in milliseconds. Null values without samples. */
public record Latency(long samples, Double min, Double p50, Double p95, Double p99, Double max) {

    public static Latency of(double[] values) {
        if (values.length == 0) {
            return new Latency(0, null, null, null, null, null);
        }
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return new Latency(sorted.length, sorted[0], percentile(sorted, 50), percentile(sorted, 95),
                percentile(sorted, 99), sorted[sorted.length - 1]);
    }

    /** The smallest measured value that at least this share of all values does not exceed. */
    private static double percentile(double[] sorted, int percent) {
        return sorted[(int) Math.ceil(percent / 100.0 * sorted.length) - 1];
    }
}

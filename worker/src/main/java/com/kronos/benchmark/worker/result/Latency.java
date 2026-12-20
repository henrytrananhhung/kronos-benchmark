package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Arrays;

/**
 * Distribution of single measurements in milliseconds. Null values without samples. Several distributions are never
 * averaged: an overall one is calculated from all single measurements together.
 *
 * @param mean the arithmetic mean of all samples, so weighted by their number. Missing in results written before benchmark
 *             definition version 3, and left out without samples, so that older results are written as they were
 */
public record Latency(long samples, Double min, Double p50, Double p95, Double p99, Double max,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double mean) {

    public static Latency of(double[] values) {
        if (values.length == 0) {
            return new Latency(0, null, null, null, null, null, null);
        }
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return new Latency(sorted.length, sorted[0], percentile(sorted, 50), percentile(sorted, 95),
                percentile(sorted, 99), sorted[sorted.length - 1], Arrays.stream(sorted).sum() / sorted.length);
    }

    /** The smallest measured value that at least this share of all values does not exceed. */
    private static double percentile(double[] sorted, int percent) {
        return sorted[(int) Math.ceil(percent / 100.0 * sorted.length) - 1];
    }
}

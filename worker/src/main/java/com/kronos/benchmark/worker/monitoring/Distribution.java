package com.kronos.benchmark.worker.monitoring;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntToDoubleFunction;
import tools.jackson.databind.JsonNode;

/**
 * Many measurements of one minute: their number, their mean and how many fell into which bucket.
 *
 * @param bounds the limits between the buckets, in ascending order. The first bucket lies below the first limit, the last
 *               one above the last. Empty when the buckets are not known
 */
record Distribution(long count, double mean, double[] bounds, long[] counts) {

    private static final double[] UNKNOWN = {};

    static Distribution of(JsonNode value) {
        double[] bounds = bounds(value.path("bucketOptions"));
        long[] counts = new long[bounds.length + 1];
        int position = 0;
        for (JsonNode bucket : value.path("bucketCounts")) {
            if (position < counts.length) {
                // Google writes whole numbers as text.
                counts[position++] = Long.parseLong(bucket.asString());
            }
        }
        return new Distribution(Long.parseLong(value.path("count").asString("0")), value.path("mean").asDouble(0),
                bounds, counts);
    }

    private static double[] bounds(JsonNode options) {
        if (options.has("explicitBuckets")) {
            List<Double> bounds = new ArrayList<>();
            options.at("/explicitBuckets/bounds").forEach(bound -> bounds.add(bound.asDouble()));
            return bounds.stream().mapToDouble(Double::doubleValue).toArray();
        }
        if (options.has("exponentialBuckets")) {
            JsonNode buckets = options.path("exponentialBuckets");
            return bounds(buckets, i -> buckets.path("scale").asDouble()
                    * Math.pow(buckets.path("growthFactor").asDouble(), i));
        }
        if (options.has("linearBuckets")) {
            JsonNode buckets = options.path("linearBuckets");
            return bounds(buckets, i -> buckets.path("offset").asDouble(0) + buckets.path("width").asDouble() * i);
        }
        return UNKNOWN;
    }

    private static double[] bounds(JsonNode buckets, IntToDoubleFunction bound) {
        double[] bounds = new double[buckets.path("numFiniteBuckets").asInt() + 1];
        Arrays.setAll(bounds, bound);
        return bounds;
    }

    /** Both together. With different buckets only the number and the mean survive, never a guessed percentile. */
    Distribution plus(Distribution other) {
        if (count == 0) {
            return other;
        }
        if (other.count == 0) {
            return this;
        }
        long sum = count + other.count;
        double both = (mean * count + other.mean * other.count) / sum;
        if (!Arrays.equals(bounds, other.bounds)) {
            return new Distribution(sum, both, UNKNOWN, new long[1]);
        }
        long[] merged = new long[counts.length];
        Arrays.setAll(merged, i -> counts[i] + other.counts[i]);
        return new Distribution(sum, both, bounds, merged);
    }

    Double average() {
        return count == 0 ? null : mean;
    }

    /**
     * An estimate: inside its bucket the values are assumed to be spread evenly. Above the last limit nothing is known, so
     * the last limit itself is the answer.
     */
    Double percentile(double share) {
        if (count == 0 || bounds.length == 0) {
            return null;
        }
        double wanted = share * Arrays.stream(counts).sum();
        long below = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0 && below + counts[i] >= wanted) {
                if (i == bounds.length) {
                    return bounds[i - 1];
                }
                double from = i == 0 ? Math.min(0, bounds[0]) : bounds[i - 1];
                return from + (bounds[i] - from) * (wanted - below) / counts[i];
            }
            below += counts[i];
        }
        return null;
    }
}

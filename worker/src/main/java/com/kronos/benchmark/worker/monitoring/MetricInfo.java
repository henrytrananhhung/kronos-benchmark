package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.Metric.Point;
import com.kronos.benchmark.core.model.monitoring.MetricAggregation;
import com.kronos.benchmark.core.model.monitoring.MetricGroup;
import com.kronos.benchmark.core.model.monitoring.MetricKind;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;

/** What Kronos calls one measurement, and how its values become a {@link Metric}. */
record MetricInfo(String id, String label, MetricGroup group, String unit, String setting, MetricKind kind,
        boolean essential) {

    static final double PER_SECOND = 1.0 / 60;
    static final double PERCENT = 100;
    static final double MEGABYTES_PER_SECOND = 1.0 / 60 / 1_000_000;

    /** The overall value is the average of the full minutes. */
    Metric average(Minutes minutes, Map<Instant, Double> values, double scale, MissingReason empty) {
        List<Double> full = minutes.shown().stream().filter(minutes::isFull).map(values::get).filter(Objects::nonNull)
                .toList();
        Double overall = full.isEmpty() ? null
                : full.stream().mapToDouble(Double::doubleValue).sum() / full.size() * scale;
        return metric(minutes, MetricAggregation.AVERAGE, overall, end -> scaled(values.get(end), scale), empty);
    }

    /** The overall value is the sum of all minutes that touch the load. */
    Metric total(Minutes minutes, Map<Instant, Double> values, MissingReason empty) {
        double overall = minutes.shown().stream().filter(minutes::touches).map(values::get).filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue).sum();
        return metric(minutes, MetricAggregation.TOTAL, overall, values::get, empty);
    }

    /** One number as a share of another, both counted over the full minutes. Never an average of shares. */
    Metric share(Minutes minutes, Map<Instant, Double> part, Map<Instant, Double> whole, MissingReason empty) {
        List<Instant> full = minutes.shown().stream().filter(minutes::isFull).filter(whole::containsKey).toList();
        double all = full.stream().mapToDouble(whole::get).sum();
        double parts = full.stream().mapToDouble(end -> part.getOrDefault(end, 0.0)).sum();
        return metric(minutes, MetricAggregation.AVERAGE, all == 0 ? null : parts / all * PERCENT,
                end -> whole.getOrDefault(end, 0.0) == 0 ? null
                        : part.getOrDefault(end, 0.0) / whole.get(end) * PERCENT, empty);
    }

    /** The mean of everything that was measured in the full minutes, not the mean of the minutes. */
    Metric mean(Minutes minutes, Map<Instant, Distribution> values, double scale, MissingReason empty) {
        return distribution(minutes, values, MetricAggregation.AVERAGE, Distribution::average, scale, empty);
    }

    /** From the merged buckets of the full minutes. Percentiles are never averaged. */
    Metric percentile(Minutes minutes, Map<Instant, Distribution> values, double share, double scale,
            MissingReason empty) {
        return distribution(minutes, values, MetricAggregation.PERCENTILE, found -> found.percentile(share), scale,
                empty);
    }

    private Metric distribution(Minutes minutes, Map<Instant, Distribution> values, MetricAggregation aggregation,
            Function<Distribution, Double> read, double scale, MissingReason empty) {
        Double overall = minutes.shown().stream().filter(minutes::isFull).map(values::get).filter(Objects::nonNull)
                .reduce(Distribution::plus).map(read).orElse(null);
        return metric(minutes, aggregation, scaled(overall, scale),
                end -> values.containsKey(end) ? scaled(read.apply(values.get(end)), scale) : null, empty);
    }

    private Metric metric(Minutes minutes, MetricAggregation aggregation, Double overall,
            Function<Instant, Double> value, MissingReason empty) {
        List<Point> points = new ArrayList<>();
        Double highest = null;
        for (Instant end : minutes.shown()) {
            Double found = rounded(value.apply(end));
            points.add(new Point(minutes.second(end), found));
            if (found != null && minutes.touches(end) && (highest == null || found > highest)) {
                highest = found;
            }
        }
        // Values only before or after the load say nothing about it.
        return highest == null ? missing(empty)
                : new Metric(id, label, group, unit, setting, kind, essential, aggregation, rounded(overall), highest,
                        points, null);
    }

    Metric missing(MissingReason reason) {
        return new Metric(id, label, group, unit, setting, kind, essential, null, null, null, List.of(), reason);
    }

    private static Double scaled(Double value, double scale) {
        return value == null ? null : value * scale;
    }

    private static Double rounded(Double value) {
        return value == null ? null : Math.round(value * 1_000) / 1_000.0;
    }

    /** Where the whole has a value but the part has none, the part was zero. */
    static SortedMap<Instant, Double> zeroWhereAbsent(Map<Instant, Double> part, Map<Instant, Double> whole) {
        SortedMap<Instant, Double> filled = new TreeMap<>(part);
        whole.keySet().forEach(end -> filled.putIfAbsent(end, 0.0));
        return filled;
    }
}

package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * One measurement during one execution. Its names are written by Kronos, so they never contain a name of the participant.
 *
 * @param setting       the ID of the {@link Setting} that limits it, or null
 * @param kind          how the values came about
 * @param essential     whether a collection without it is incomplete
 * @param overall       over the minutes that lie completely inside the measured load. Null when there is none
 * @param highestMinute the highest of all minutes that touch the measured load. Shorter peaks stay invisible
 * @param points        one per minute, also shortly before and after the load. A minute without a value is a gap
 * @param missing       why there is no value at all, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Metric(
        String id, String label, MetricGroup group, String unit, String setting, MetricKind kind, boolean essential,
        MetricAggregation aggregation, Double overall, Double highestMinute, List<Point> points, MissingReason missing) {

    /**
     * @param second the middle of the minute, counted from the start of the measured load
     * @param value  null when Google has none for this minute
     */
    public record Point(long second, Double value) {
    }

    public Metric {
        points = List.copyOf(points);
    }

    /** The same measurement without any value, for this reason. */
    public Metric missing(MissingReason reason) {
        return new Metric(id, label, group, unit, setting, kind, essential, null, null, null, List.of(), reason);
    }
}

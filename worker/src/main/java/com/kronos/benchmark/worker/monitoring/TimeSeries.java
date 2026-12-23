package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.MissingReason;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * One measurement as Google has it: one line per revision, answer class or state, with one value per minute. A minute is
 * named by its end.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class TimeSeries {

    /** Far more than a run of this benchmark needs. A larger answer is refused instead of being read in part. */
    private static final int MOST_PAGES = 20;

    private record Line(Map<String, String> labels, SortedMap<Instant, JsonNode> values) {
    }

    private final List<Line> lines;

    /**
     * @param metric  the full name of the measurement
     * @param filter  selects the resource, made of checked names only
     * @param aligner how Google combines what it has within a minute
     * @param from    a full minute
     * @param to      a full minute, not in the future
     */
    static TimeSeries read(GoogleClient client, String projectId, String metric, String filter, String aligner,
            Instant from, Instant to) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("filter", "metric.type=\"" + metric + "\" AND " + filter);
        query.put("interval.startTime", from.toString());
        query.put("interval.endTime", to.toString());
        query.put("aggregation.alignmentPeriod", "60s");
        query.put("aggregation.perSeriesAligner", aligner);
        List<Line> lines = new ArrayList<>();
        for (int page = 0; page < MOST_PAGES; page++) {
            JsonNode answer;
            try {
                answer = client.get(client.addresses().monitoring(), "/v3/projects/" + projectId + "/timeSeries", query);
            } catch (GoogleException e) {
                if (e.reason() == MissingReason.NOT_FOUND) {
                    // The project has never had such a measurement. That is an answer, not a problem.
                    return new TimeSeries(List.of());
                }
                throw e;
            }
            answer.path("timeSeries").forEach(series -> lines.add(line(series)));
            String next = answer.path("nextPageToken").asString("");
            if (next.isEmpty()) {
                return new TimeSeries(lines);
            }
            query.put("pageToken", next);
        }
        throw new GoogleException(MissingReason.ERROR);
    }

    private static Line line(JsonNode series) {
        Map<String, String> labels = new HashMap<>();
        series.at("/metric/labels").properties()
                .forEach(entry -> labels.put(entry.getKey(), entry.getValue().asString()));
        SortedMap<Instant, JsonNode> values = new TreeMap<>();
        series.path("points").forEach(point ->
                values.put(Instant.parse(point.at("/interval/endTime").asString()), point.path("value")));
        return new Line(labels, values);
    }

    /** The sum of all lines, per minute. */
    SortedMap<Instant, Double> sums() {
        return sums(labels -> true);
    }

    /** The sum of the lines with these labels. Empty when there is none. */
    SortedMap<Instant, Double> sums(Predicate<Map<String, String>> wanted) {
        return combine(wanted, TimeSeries::number, Double::sum);
    }

    SortedMap<Instant, Distribution> distributions() {
        return combine(labels -> true, value -> Distribution.of(value.path("distributionValue")), Distribution::plus);
    }

    private <T> SortedMap<Instant, T> combine(
            Predicate<Map<String, String>> wanted, Function<JsonNode, T> read, BinaryOperator<T> add) {
        SortedMap<Instant, T> combined = new TreeMap<>();
        lines.stream().filter(line -> wanted.test(line.labels()))
                .forEach(line -> line.values().forEach((end, value) -> combined.merge(end, read.apply(value), add)));
        return combined;
    }

    private static double number(JsonNode value) {
        return value.has("int64Value") ? Long.parseLong(value.path("int64Value").asString())
                : value.path("doubleValue").asDouble();
    }
}

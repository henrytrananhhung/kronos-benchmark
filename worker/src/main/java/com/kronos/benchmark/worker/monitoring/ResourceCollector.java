package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * Reads the configuration and the measurements of one kind of resource. One more kind is one more subclass, named in
 * {@link Monitor}.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
abstract class ResourceCollector {

    @Getter(AccessLevel.PACKAGE)
    private final GoogleClient client;

    abstract ResourceType type();

    /** Copies single sizes and limits. Everything else in the answer, such as environment values, is dropped. */
    abstract Snapshot configuration(String projectId, MonitoredResource resource, Instant now);

    /** @param empty the reason to give when Google has no value */
    abstract List<Metric> metrics(String projectId, MonitoredResource resource, Minutes minutes, MissingReason empty);

    /** A measurement that every such resource has. It shows whether measurements can be read at all. */
    abstract String probe();

    abstract String filter(String projectId, MonitoredResource resource);

    /** Fails when measurements may not be read. That there is none yet is fine. */
    void requireReadable(String projectId, MonitoredResource resource, Instant now) {
        Instant to = now.truncatedTo(ChronoUnit.MINUTES);
        TimeSeries.read(client, projectId, probe(), filter(projectId, resource), "ALIGN_NONE",
                to.minus(Duration.ofMinutes(5)), to);
    }

    /** A name of Google such as {@code projects/p/locations/r/services/s}, split into region and name. */
    private static final Pattern LOCATED =
            Pattern.compile("projects/[^/]+/locations/([a-z0-9-]{1,40})/(\\w+)/([a-z][a-z0-9-]{0,95})");
    /** Enough for every project that Kronos is meant for; more is not read. */
    private static final int MOST_PAGES = 20;

    /**
     * Every resource of this kind in the project, for the check whether an application named all of them (decision 108).
     * Kinds that nobody has to name list nothing.
     */
    List<MonitoredResource> list(String projectId) {
        return List.of();
    }

    record Located(String region, String name) {
    }

    static Optional<Located> located(String name, String collection) {
        Matcher matcher = LOCATED.matcher(name);
        return matcher.matches() && matcher.group(2).equals(collection)
                ? Optional.of(new Located(matcher.group(1), matcher.group(3))) : Optional.empty();
    }

    /** Reads every page of a list of Google. */
    void pages(String host, String path, String field, Consumer<JsonNode> each) {
        String next = "";
        for (int page = 0; page < MOST_PAGES; page++) {
            JsonNode answer = client.get(host, path, next.isEmpty() ? Map.of() : Map.of("pageToken", next));
            answer.path(field).forEach(each);
            next = answer.path("nextPageToken").asString("");
            if (next.isEmpty()) {
                return;
            }
        }
    }

    TimeSeries read(String projectId, MonitoredResource resource, String metric, String aligner, Minutes minutes) {
        return TimeSeries.read(client, projectId, metric, filter(projectId, resource), aligner, minutes.from(),
                minutes.to());
    }

    /** Measurements that cannot be read are missing for a reason, and the others are still read. */
    static void add(List<Metric> all, List<MetricInfo> expected, Supplier<List<Metric>> read) {
        try {
            all.addAll(read.get());
        } catch (GoogleException e) {
            expected.forEach(info -> all.add(info.missing(e.reason())));
        }
    }
}

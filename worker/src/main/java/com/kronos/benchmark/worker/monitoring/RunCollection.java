package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.ExecutionMetrics;
import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest.TargetState;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ResourceResult;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The steps of one collection. Every step takes what was known before and returns what is known now, so the monitor can
 * be stopped at any time and goes on from the last file.
 */
final class RunCollection {

    private static final Logger LOG = LoggerFactory.getLogger(RunCollection.class);

    /** Two minutes of context after the load, the minute they end in, and the four minutes that Google needs at most. */
    static final Duration FIRST_ATTEMPT = Duration.ofMinutes(7);
    static final Duration NEXT_ATTEMPT = Duration.ofMinutes(2);
    static final int MOST_ATTEMPTS = 10;
    /** After this time, a value that is missing will not come any more. */
    private static final Duration SETTLED = Duration.ofMinutes(30);

    private final Map<ResourceType, ResourceCollector> collectors;

    RunCollection(List<ResourceCollector> collectors) {
        this.collectors = collectors.stream().collect(Collectors.toMap(ResourceCollector::type, found -> found));
    }

    /**
     * Begins the work for a request. At the start of a run it reads the configuration as it is before the load.
     *
     * @param earlier the result for an older token, or null. What it knows about the same resources still holds
     */
    MonitoringResult begin(MonitoringRequest request, MonitoringResult earlier, Instant now) {
        List<ResourceResult> resources = resources(request).stream()
                .map(resource -> earlier == null ? resource : earlier.resources().stream()
                        .filter(resource::isSameAs).findFirst().map(known -> renamed(known, resource.id()))
                        .orElse(resource))
                .map(resource -> request.executions() == null ? withConfiguration(resource, now) : resource).toList();
        return new MonitoringResult(request.schemaVersion(), request.runId(), request.token(), 0, null, false, now,
                resources);
    }

    private static List<ResourceResult> resources(MonitoringRequest request) {
        List<ResourceResult> resources = new ArrayList<>();
        MonitoringTarget target = request.target();
        // The portal has checked both already. The monitor does not rely on it.
        if (request.targetState() == TargetState.INCLUDED && target != null && target.problems().isEmpty()) {
            for (ResourceType type : ResourceType.values()) {
                List<MonitoredResource> named =
                        target.resources().stream().filter(resource -> resource.type() == type).toList();
                for (int i = 0; i < named.size(); i++) {
                    resources.add(new ResourceResult(id(type) + "-" + (i + 1), type, target.projectId(),
                            named.get(i).name(), named.get(i).region(), List.of(), null, List.of()));
                }
            }
        }
        resources.add(new ResourceResult(id(ResourceType.KRONOS_VM), ResourceType.KRONOS_VM, null, null, null, List.of(),
                null, List.of()));
        return resources;
    }

    private static String id(ResourceType type) {
        return type.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static ResourceResult renamed(ResourceResult known, String id) {
        return new ResourceResult(id, known.type(), known.projectId(), known.name(), known.region(), known.snapshots(),
                known.configurationProblem(), known.executions());
    }

    private static Instant lastLoadEnd(MonitoringRequest request) {
        return request.executions().stream().map(window -> window.timing().loadEndedAt()).max(Instant::compareTo)
                .orElseThrow();
    }

    /** The load is over: reads the configuration once more, unless that was done already, and plans the first attempt. */
    MonitoringResult prepare(MonitoringResult result, MonitoringRequest request, Instant now) {
        Instant end = lastLoadEnd(request);
        List<ResourceResult> resources = result.resources().stream()
                .map(resource -> resource.snapshots().stream().flatMap(Snapshot::readings)
                        .anyMatch(moment -> !moment.isBefore(end)) ? resource : withConfiguration(resource, now))
                .toList();
        Instant first = end.plus(FIRST_ATTEMPT);
        return new MonitoringResult(result.schemaVersion(), result.runId(), result.token(), result.attempts(),
                first.isBefore(now) ? now : first, false, now, resources);
    }

    /**
     * Adds configurations read while the run waits or runs: a new snapshot when something changed, otherwise only the
     * moment of the reading on the last one.
     *
     * @param read the configuration of each resource, by its name. The computer of Kronos has neither project nor name
     */
    static MonitoringResult withReadings(MonitoringResult result, Map<MonitoredResource, Snapshot> read) {
        List<ResourceResult> resources = result.resources().stream().map(resource -> {
            Snapshot snapshot = read.get(named(resource));
            if (snapshot == null) {
                return resource;
            }
            List<Snapshot> snapshots = new ArrayList<>(resource.snapshots());
            if (!snapshots.isEmpty() && snapshots.getLast().isSameAs(snapshot)) {
                snapshots.set(snapshots.size() - 1, snapshots.getLast().readAgain(snapshot.capturedAt()));
            } else {
                snapshots.add(snapshot);
            }
            return new ResourceResult(resource.id(), resource.type(), resource.projectId(), resource.name(),
                    resource.region(), snapshots, null, resource.executions());
        }).toList();
        return new MonitoringResult(result.schemaVersion(), result.runId(), result.token(), result.attempts(),
                result.nextAttemptAt(), result.finished(), result.updatedAt(), resources);
    }

    /** Counts the attempt before it begins, so that a crash in the middle cannot repeat it for ever. */
    static MonitoringResult counted(MonitoringResult result, Instant now) {
        return new MonitoringResult(result.schemaVersion(), result.runId(), result.token(), result.attempts() + 1,
                now.plus(NEXT_ATTEMPT), false, now, result.resources());
    }

    /** Asks Google for everything that is still missing. */
    MonitoringResult attempt(MonitoringResult result, MonitoringRequest request, Instant now) {
        boolean last = result.attempts() >= MOST_ATTEMPTS;
        MissingReason empty = last || now.isAfter(lastLoadEnd(request).plus(SETTLED)) ? MissingReason.NO_DATA
                : MissingReason.NOT_YET_VISIBLE;
        List<ResourceResult> resources = result.resources().stream()
                .map(resource -> result.attempts() > 1 && !canImprove(resource) ? resource
                        : withMetrics(resource, request.executions(), empty))
                .toList();
        boolean finished = last || resources.stream().noneMatch(RunCollection::canImprove);
        if (finished) {
            resources = resources.stream().map(RunCollection::withoutHope).toList();
        }
        return new MonitoringResult(result.schemaVersion(), result.runId(), result.token(), result.attempts(),
                finished ? null : result.nextAttemptAt(), finished, now, resources);
    }

    static MonitoringResult finished(MonitoringResult result, Instant now) {
        return new MonitoringResult(result.schemaVersion(), result.runId(), result.token(), result.attempts(), null, true,
                now, result.resources());
    }

    /** Whether something essential is missing that a later attempt may bring. */
    private static boolean canImprove(ResourceResult resource) {
        return resource.executions().stream().flatMap(execution -> execution.metrics().stream())
                .anyMatch(metric -> metric.essential() && metric.missing() != null && metric.missing().temporary());
    }

    /** Nobody asks again, so nothing may be called "not yet visible" any more. */
    private static ResourceResult withoutHope(ResourceResult resource) {
        return with(resource, resource.executions().stream().map(execution -> new ExecutionMetrics(
                execution.executionId(), execution.metrics().stream().map(metric ->
                        metric.missing() == MissingReason.NOT_YET_VISIBLE ? metric.missing(MissingReason.NO_DATA) : metric)
                .toList())).toList());
    }

    private static ResourceResult with(ResourceResult resource, List<ExecutionMetrics> executions) {
        return new ResourceResult(resource.id(), resource.type(), resource.projectId(), resource.name(), resource.region(),
                resource.snapshots(), resource.configurationProblem(), executions);
    }

    private ResourceResult withConfiguration(ResourceResult resource, Instant now) {
        List<Snapshot> snapshots = new ArrayList<>(resource.snapshots());
        MissingReason problem = null;
        try {
            snapshots.add(collectors.get(resource.type()).configuration(resource.projectId(), named(resource), now));
        } catch (GoogleException e) {
            problem = e.reason();
            LOG.warn("The configuration of {} cannot be read: {}", resource.id(), problem);
        }
        return new ResourceResult(resource.id(), resource.type(), resource.projectId(), resource.name(), resource.region(),
                snapshots, problem, resource.executions());
    }

    private ResourceResult withMetrics(ResourceResult resource, List<LoadWindow> windows, MissingReason empty) {
        List<ExecutionMetrics> executions = windows.stream().map(window -> {
            List<Metric> found = collectors.get(resource.type())
                    .metrics(resource.projectId(), named(resource), Minutes.of(window, windows), empty);
            return new ExecutionMetrics(window.executionId(), better(found, known(resource, window.executionId())));
        }).toList();
        return with(resource, executions);
    }

    private static Map<String, Metric> known(ResourceResult resource, String executionId) {
        return resource.executions().stream().filter(execution -> execution.executionId().equals(executionId))
                .flatMap(execution -> execution.metrics().stream())
                .collect(Collectors.toMap(Metric::id, metric -> metric));
    }

    /** A value that an earlier attempt has read is never lost because a later one failed. */
    private static List<Metric> better(List<Metric> found, Map<String, Metric> known) {
        return found.stream().map(metric -> {
            Metric earlier = known.get(metric.id());
            return metric.missing() != null && earlier != null && earlier.missing() == null ? earlier : metric;
        }).toList();
    }

    private static MonitoredResource named(ResourceResult resource) {
        return new MonitoredResource(resource.type(), resource.name(), resource.region());
    }
}

package com.kronos.benchmark.portal.service.monitoring;

import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.ResourceResult;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse.Configuration;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse.Moment;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse.Names;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse.Resource;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse.Status;
import com.kronos.benchmark.portal.dto.monitoring.MeasuredExecution;
import com.kronos.benchmark.portal.dto.monitoring.MeasuredExecution.Second;
import com.kronos.benchmark.portal.model.monitoring.EvidenceDecision;
import com.kronos.benchmark.portal.model.run.RunRecord;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Turns the files of the monitor and the worker into what one person may see of them. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class InfrastructureReport {

    /** What to say about the application's resources. */
    static Status status(boolean enabled, Optional<MonitoringRequest> request, List<Resource> resources) {
        if (request.isEmpty()) {
            return enabled ? Status.NOT_RECORDED : Status.OFF;
        }
        return switch (request.get().targetState()) {
            case NOT_SET_UP -> Status.NOT_SET_UP;
            case NOT_APPROVED -> Status.NOT_APPROVED;
            case WITHDRAWN -> Status.WITHDRAWN;
            case INCLUDED -> request.get().executions() == null ? Status.WAITING
                    : request.get().executions().isEmpty() ? Status.NO_LOAD
                    : together(resources.stream().map(Resource::status).toList());
        };
    }

    private static Status together(List<Status> resources) {
        if (resources.isEmpty() || resources.contains(Status.PENDING)) {
            return Status.PENDING;
        }
        return resources.stream().distinct().count() == 1 ? resources.getFirst() : Status.PARTIAL;
    }

    static List<Resource> resources(
            RunRecord run, MonitoringRequest request, MonitoringResult result, boolean withNames) {
        return result.resources().stream().filter(resource -> resource.type() != ResourceType.KRONOS_VM)
                .map(resource -> resource(resource, run, request, result, withNames)).toList();
    }

    static Resource kronos(RunRecord run, MonitoringRequest request, MonitoringResult result) {
        return result.resources().stream().filter(resource -> resource.type() == ResourceType.KRONOS_VM).findFirst()
                .map(resource -> resource(resource, run, request, result, false)).orElse(null);
    }

    private static Resource resource(
            ResourceResult resource, RunRecord run, MonitoringRequest request, MonitoringResult result,
            boolean withNames) {
        List<Snapshot> snapshots = resource.snapshots();
        // Any difference counts, also a change that was undone later.
        Boolean changed = snapshots.size() < 2 && snapshots.stream().allMatch(found -> found.readAgainAt().isEmpty())
                ? null : snapshots.stream().anyMatch(found -> !found.isSameAs(snapshots.getFirst()));
        String number = resource.type() == ResourceType.KRONOS_VM ? ""
                : " " + resource.id().substring(resource.id().lastIndexOf('-') + 1);
        return new Resource(resource.id(), resource.type(), isOptional(resource.type(), run.ownership().evidence()),
                resource.type().label() + number,
                !withNames ? null : new Names(resource.projectId(), resource.name(), resource.region(),
                        snapshots.isEmpty() ? null : snapshots.getFirst().revision()),
                status(resource, result.finished()),
                snapshots.stream().map(snapshot -> new Configuration(snapshot.capturedAt(),
                        moment(snapshot.capturedAt(), request.executions()), snapshot.settings(),
                        snapshot.readAgainAt())).toList(),
                changed, resource.configurationProblem(), resource.executions());
    }

    /** In runs from before Redis became optional, its measurements count for the official record. */
    private static boolean isOptional(ResourceType type, EvidenceDecision evidence) {
        return !type.required() && (evidence == null || !evidence.needs(type));
    }

    private static Moment moment(Instant captured, List<LoadWindow> windows) {
        if (windows == null || windows.isEmpty()
                || windows.stream().allMatch(window -> captured.isBefore(window.timing().loadStartedAt()))) {
            return Moment.BEFORE_LOAD;
        }
        return windows.stream().noneMatch(window -> captured.isBefore(window.timing().loadEndedAt()))
                ? Moment.AFTER_LOAD : Moment.DURING_LOAD;
    }

    private static Status status(ResourceResult resource, boolean finished) {
        if (!finished) {
            return Status.PENDING;
        }
        List<Metric> metrics = resource.executions().stream().flatMap(execution -> execution.metrics().stream()).toList();
        if (metrics.stream().allMatch(metric -> metric.missing() != null)) {
            return Status.UNAVAILABLE;
        }
        return metrics.stream().anyMatch(metric -> metric.essential() && metric.missing() != null)
                || resource.snapshots().isEmpty() ? Status.PARTIAL : Status.COLLECTED;
    }

    static MeasuredExecution execution(String id, LoadTiming timing, List<GeneratorSample> samples) {
        if (timing == null) {
            return new MeasuredExecution(id, null, List.of());
        }
        Instant start = timing.measuredFrom() == null ? timing.loadStartedAt() : timing.measuredFrom();
        return new MeasuredExecution(id, timing, samples.stream()
                .map(sample -> new Second(Duration.between(start, Instant.ofEpochMilli(sample.at())).toSeconds(), sample))
                .toList());
    }
}

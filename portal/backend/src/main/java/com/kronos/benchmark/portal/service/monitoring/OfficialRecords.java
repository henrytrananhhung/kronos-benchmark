package com.kronos.benchmark.portal.service.monitoring;

import com.kronos.benchmark.core.model.monitoring.ExecutionMetrics;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.ResourceResult;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.monitoring.TargetState;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.PresetCategory;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.portal.dto.monitoring.MeasuredExecution;
import com.kronos.benchmark.portal.dto.monitoring.OfficialStatus;
import com.kronos.benchmark.portal.dto.monitoring.OfficialStatus.EvidenceStatus;
import com.kronos.benchmark.portal.dto.monitoring.OfficialStatus.RecordStatus;
import com.kronos.benchmark.portal.model.monitoring.EvidenceDecision;
import com.kronos.benchmark.portal.model.run.RunRecord;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * The official record of a run and the completeness of its infrastructure evidence (decision 108). Computed from the files
 * each time, so it follows late measurements; it never changes the verdict of {@code result.json}.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class OfficialRecords {

    /** Missing measurements are asked for again this often, for this long after the load. */
    static final Duration RETRY_EVERY = Duration.ofHours(6);
    static final Duration RETRY_FOR = Duration.ofDays(7);

    /**
     * @param executions the executions of {@code result.json}, with their load times and generator samples
     * @return null while the run is active: nothing is decided then
     */
    static OfficialStatus assess(RunRecord run, List<MeasuredExecution> executions, Optional<MonitoringRequest> request,
            Optional<MonitoringResult> result, Instant now) {
        if (run.queued() || run.status() == null || run.status().state() == RunState.RUNNING) {
            return null;
        }
        EvidenceDecision decision = run.ownership().evidence();
        // A run that never started has no run spec, so its preset is unknown; the decision at its start still says.
        boolean official = run.preset() != null ? run.preset().category() == PresetCategory.OFFICIAL
                : decision != null && decision.basis() != EvidenceDecision.Basis.NOT_OFFICIAL;
        if (!official) {
            return new OfficialStatus(RecordStatus.NOT_OFFICIAL,
                    decision == null ? EvidenceStatus.NOT_ASSESSED : EvidenceStatus.NOT_REQUIRED,
                    List.of("Trials and custom benchmarks are never official"), null);
        }
        if (decision == null) {
            return new OfficialStatus(RecordStatus.NOT_ASSESSED, EvidenceStatus.NOT_ASSESSED, List.of(
                    "Started before Kronos recorded whether infrastructure evidence is needed, or from the command line"),
                    null);
        }
        List<String> reasons = new ArrayList<>();
        Evidence evidence = decision.required() ? evidence(run, executions, request, result, now)
                : new Evidence(EvidenceStatus.NOT_REQUIRED, List.of(), null);
        if (!decision.required()) {
            reasons.add(switch (decision.basis()) {
                case OUTSIDE_GOOGLE_CLOUD -> "An administrator confirmed that the application runs outside Google Cloud, "
                        + "so no infrastructure evidence is possible";
                case MONITORING_OFF -> "This Kronos has no infrastructure monitoring, so no infrastructure evidence is "
                        + "needed";
                default -> "No infrastructure evidence is needed";
            });
        }
        if (!executed(run, executions)) {
            List<String> why = new ArrayList<>(List.of(notExecuted(run)));
            return new OfficialStatus(RecordStatus.NOT_EXECUTED, evidence.status(), why, null);
        }
        reasons.addAll(evidence.reasons());
        RecordStatus record = switch (evidence.status()) {
            case COMPLETE, NOT_REQUIRED -> RecordStatus.COMPLETE;
            case PENDING -> RecordStatus.EVIDENCE_PENDING;
            default -> RecordStatus.EVIDENCE_INCOMPLETE;
        };
        return new OfficialStatus(record, evidence.status(), reasons, evidence.nextAttemptAt());
    }

    private static String notExecuted(RunRecord run) {
        if (run.status().state() == RunState.NOT_STARTED) {
            String detail = run.status().detail();
            return "The run was not started" + (detail == null ? "" : ": " + detail);
        }
        if (run.status().verdict() == null) {
            return "The run ended without a verdict";
        }
        return "Not every execution of the official benchmark ran with a measured load";
    }

    /** Finished with a verdict, and every planned execution ran with a measured window. A valid FAIL counts. */
    static boolean executed(RunRecord run, List<MeasuredExecution> executions) {
        if (run.status() == null || run.status().state() != RunState.FINISHED || run.status().verdict() == null
                || run.workloads() == null || !run.workloads().isArray() || run.workloads().isEmpty()) {
            return false;
        }
        for (JsonNode workload : run.workloads()) {
            String id = workload.path("id").asString("");
            boolean measured = executions.stream().anyMatch(execution -> execution.id().equals(id)
                    && execution.timing() != null && execution.timing().measuredFrom() != null
                    && execution.timing().measuredTo() != null);
            if (!measured) {
                return false;
            }
        }
        return true;
    }

    private record Evidence(EvidenceStatus status, List<String> reasons, Instant nextAttemptAt) {
    }

    private static Evidence evidence(RunRecord run, List<MeasuredExecution> executions,
            Optional<MonitoringRequest> request, Optional<MonitoringResult> result, Instant now) {
        if (request.isEmpty()) {
            return new Evidence(EvidenceStatus.INCOMPLETE, List.of("No measurements were asked for this run"), null);
        }
        if (request.get().targetState() != TargetState.INCLUDED) {
            return new Evidence(EvidenceStatus.INCOMPLETE, List.of(
                    "The approval of the application's project was withdrawn, so its resources were not measured"),
                    null);
        }
        if (request.get().executions() == null || result.isEmpty() || !result.get().finished()) {
            return new Evidence(EvidenceStatus.PENDING, List.of("The measurements are still being collected"),
                    result.map(MonitoringResult::nextAttemptAt).orElse(null));
        }
        List<String> gaps = gaps(run, executions, result.get());
        if (gaps.isEmpty()) {
            return new Evidence(EvidenceStatus.COMPLETE, List.of(), null);
        }
        Instant retry = nextRetry(executions, result.get(), now);
        return retry == null ? new Evidence(EvidenceStatus.INCOMPLETE, gaps, null)
                : new Evidence(EvidenceStatus.PENDING, gaps, retry);
    }

    /**
     * When Google is asked again for what is missing, or null when nobody asks any more: every {@link #RETRY_EVERY}
     * after the last attempt, for {@link #RETRY_FOR} after the end of the load.
     */
    static Instant nextRetry(List<MeasuredExecution> executions, MonitoringResult result, Instant now) {
        Instant end = executions.stream().map(MeasuredExecution::timing).filter(timing -> timing != null
                && timing.loadEndedAt() != null).map(LoadTiming::loadEndedAt).max(Instant::compareTo).orElse(null);
        if (end == null || result.updatedAt() == null) {
            return null;
        }
        Instant next = result.updatedAt().plus(RETRY_EVERY);
        Instant last = end.plus(RETRY_FOR);
        if (next.isAfter(last)) {
            return null;
        }
        return next.isBefore(now) ? now : next;
    }

    /**
     * What the evidence of an official run lacks: for every resource that the run needs, the computer of Kronos included, its
     * configuration before and after each execution's load, and every essential measurement of every execution; for a
     * constant load, a value for every full minute of the measured load (zero is a value). The race lasts less than a
     * minute, so its minute is context only. And the generator's own samples of every execution. The rule of its start
     * decides which kinds it needs: an optional one, such as Redis, is shown in the report with what is missing, and
     * counts only in runs from before it became optional.
     */
    static List<String> gaps(RunRecord run, List<MeasuredExecution> executions, MonitoringResult result) {
        List<String> gaps = new ArrayList<>();
        List<MeasuredExecution> loads = executions.stream().filter(execution -> execution.timing() != null
                        && execution.timing().loadStartedAt() != null && execution.timing().loadEndedAt() != null)
                .sorted(Comparator.comparing(execution -> execution.timing().loadStartedAt())).toList();
        if (result.resources().stream().noneMatch(resource -> resource.type() == ResourceType.KRONOS_VM)) {
            gaps.add("The load generator of Kronos was not measured");
        }
        for (ResourceResult resource : result.resources()) {
            if (!run.ownership().evidence().needs(resource.type())) {
                continue;
            }
            String label = label(resource);
            configurationGaps(label, loads, resource.snapshots().stream().flatMap(Snapshot::readings).toList(), gaps);
            for (MeasuredExecution execution : executions) {
                if (execution.timing() == null || execution.timing().measuredFrom() == null) {
                    continue;
                }
                Optional<ExecutionMetrics> metrics = resource.executions().stream()
                        .filter(found -> found.executionId().equals(execution.id())).findFirst();
                if (metrics.isEmpty()) {
                    gaps.add(label + ", " + execution.id() + ": no measurements");
                    continue;
                }
                boolean race = isRace(run.workloads(), execution.id());
                long measured = Duration.between(execution.timing().measuredFrom(), execution.timing().measuredTo())
                        .toSeconds();
                for (Metric metric : metrics.get().metrics()) {
                    if (!metric.essential()) {
                        continue;
                    }
                    if (metric.missing() != null) {
                        gaps.add(label + ", " + execution.id() + ": " + metric.label() + " is missing ("
                                + metric.missing() + ")");
                    } else if (!race && metric.points().stream().anyMatch(point -> point.value() == null
                            && point.second() - 30 >= 0 && point.second() + 30 <= measured)) {
                        gaps.add(label + ", " + execution.id() + ": " + metric.label()
                                + " has no value for a full minute of the measured load");
                    }
                }
            }
        }
        for (MeasuredExecution execution : executions) {
            if (execution.timing() != null && execution.timing().measuredFrom() != null
                    && execution.generator().isEmpty()) {
                gaps.add(execution.id() + ": no samples of the load generator");
            }
        }
        return gaps;
    }

    /**
     * A reading of the configuration before the first load, after the last one, and between each two loads: with several
     * executions, each one has its own reading before and after it. A reading between two loads serves both.
     */
    private static void configurationGaps(String label, List<MeasuredExecution> loads, List<Instant> readings,
            List<String> gaps) {
        if (loads.isEmpty()) {
            gaps.add(label + ": no configuration from before the load");
            gaps.add(label + ": no configuration from after the load");
            return;
        }
        Instant firstStart = loads.getFirst().timing().loadStartedAt();
        if (readings.stream().noneMatch(moment -> !moment.isAfter(firstStart))) {
            gaps.add(label + ": no configuration from before the load");
        }
        for (int i = 1; i < loads.size(); i++) {
            Instant end = loads.get(i - 1).timing().loadEndedAt();
            Instant start = loads.get(i).timing().loadStartedAt();
            if (readings.stream().noneMatch(moment -> !moment.isBefore(end) && !moment.isAfter(start))) {
                gaps.add(label + ": no configuration between " + loads.get(i - 1).id() + " and " + loads.get(i).id());
            }
        }
        Instant lastEnd = loads.getLast().timing().loadEndedAt();
        if (readings.stream().noneMatch(moment -> !moment.isBefore(lastEnd))) {
            gaps.add(label + ": no configuration from after the load");
        }
    }

    private static boolean isRace(JsonNode workloads, String id) {
        if (workloads == null) {
            return false;
        }
        for (JsonNode workload : workloads) {
            if (workload.path("id").asString("").equals(id)) {
                return "RACE".equals(workload.path("type").asString(""));
            }
        }
        return false;
    }

    /** The neutral label of the report, never a name. */
    private static String label(ResourceResult resource) {
        return resource.type() == ResourceType.KRONOS_VM ? resource.type().label()
                : resource.type().label() + " " + resource.id().substring(resource.id().lastIndexOf('-') + 1);
    }
}

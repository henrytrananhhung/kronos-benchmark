package com.kronos.benchmark.portal.service.monitoring;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.monitoring.ExecutionMetrics;
import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MetricAggregation;
import com.kronos.benchmark.core.model.monitoring.MetricGroup;
import com.kronos.benchmark.core.model.monitoring.MetricKind;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ResourceResult;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.monitoring.TargetState;
import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStage;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse.Resource;
import com.kronos.benchmark.portal.dto.monitoring.MeasuredExecution;
import com.kronos.benchmark.portal.dto.monitoring.MeasuredExecution.Second;
import com.kronos.benchmark.portal.dto.monitoring.OfficialStatus;
import com.kronos.benchmark.portal.dto.monitoring.OfficialStatus.EvidenceStatus;
import com.kronos.benchmark.portal.dto.monitoring.OfficialStatus.RecordStatus;
import com.kronos.benchmark.portal.model.monitoring.EvidenceDecision;
import com.kronos.benchmark.portal.model.run.RunOwnership;
import com.kronos.benchmark.portal.model.run.RunRecord;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class OfficialRecordsTest {

    private static final Instant START = Instant.parse("2026-12-20T10:00:27Z");
    private static final LoadTiming TIMING = new LoadTiming(START, START.plusSeconds(3), START.plusSeconds(183),
            START.plusSeconds(185));
    private static final Instant NOW = START.plus(Duration.ofHours(1));
    private static final EvidenceDecision REQUIRED = EvidenceDecision.onGoogleCloud();
    /** As a portal wrote it before Redis became optional: without the kinds. */
    private static final EvidenceDecision BEFORE = JsonMappers.standard().readValue(
            "{\"required\": true, \"basis\": \"GOOGLE_CLOUD\"}", EvidenceDecision.class);
    private static final MonitoringTarget TARGET = new MonitoringTarget("private-project-1",
            List.of(new MonitoredResource(ResourceType.CLOUD_RUN, "private-service", "asia-southeast1")));

    private static JsonNode workloads(String type) {
        return JsonMappers.standard().readTree("[{\"id\": \"sustained-1\", \"type\": \"" + type + "\"}]");
    }

    private static RunRecord run(Preset preset, RunState state, Verdict verdict, String detail,
            EvidenceDecision evidence) {
        return run(preset, state, verdict, detail, evidence, workloads("SUSTAINED"));
    }

    private static RunRecord with(JsonNode workloads) {
        return run(Preset.SUSTAINED, RunState.FINISHED, Verdict.PASS, null, REQUIRED, workloads);
    }

    private static RunRecord run(Preset preset, RunState state, Verdict verdict, String detail,
            EvidenceDecision evidence, JsonNode workloads) {
        RunStatus status = new RunStatus("1", "20261220-100000-aaaaaa", state, RunStage.PUBLISH, null, 1, 1, NOW,
                verdict, detail);
        return new RunRecord("20261220-100000-aaaaaa", "parking-anna", "Anna's parking", preset, START, false, status,
                null, workloads, null, null, RunOwnership.of("anna@example.com", "anna@example.com", START,
                evidence));
    }

    private static RunRecord finished(Verdict verdict, EvidenceDecision evidence) {
        return run(Preset.SUSTAINED, RunState.FINISHED, verdict, null, evidence);
    }

    private static List<MeasuredExecution> executions() {
        return List.of(new MeasuredExecution("sustained-1", TIMING, List.of(new Second(5, new GeneratorSample(
                START.plusSeconds(8).toEpochMilli(), 12.5, null, 3.5, 90.0, 10L, 20L, 0L, 0L, 5L)))));
    }

    private static MonitoringRequest request() {
        return new MonitoringRequest("1", "20261220-100000-aaaaaa", "token", TargetState.INCLUDED, TARGET,
                List.of(new LoadWindow("sustained-1", TIMING)), true);
    }

    /** One value for each of the three full minutes of the measured load, the first of them zero. */
    private static Metric cpu(Double... values) {
        List<Metric.Point> points = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            points.add(new Metric.Point(30 + 60L * i, values[i]));
        }
        return new Metric("cpu", "CPU per instance, mean", MetricGroup.CPU, "%", "cpu", MetricKind.OBSERVED, true,
                MetricAggregation.AVERAGE, 40.0, 77.5, points, null);
    }

    private static ResourceResult resource(ResourceType type, String id, List<Snapshot> snapshots, Metric metric) {
        return new ResourceResult(id, type, type == ResourceType.KRONOS_VM ? null : "private-project-1",
                type == ResourceType.KRONOS_VM ? null : "private-service", null, snapshots, null,
                List.of(new ExecutionMetrics("sustained-1", List.of(metric))));
    }

    private static List<Snapshot> bracketing() {
        return List.of(new Snapshot(START.minusSeconds(60), null, List.of()),
                new Snapshot(TIMING.loadEndedAt().plusSeconds(60), null, List.of()));
    }

    private static MonitoringResult result(Instant updatedAt, ResourceResult... resources) {
        return new MonitoringResult("1", "20261220-100000-aaaaaa", "token", 1, null, true, updatedAt, List.of(resources));
    }

    private static MonitoringResult complete() {
        return result(NOW, resource(ResourceType.CLOUD_RUN, "cloud-run-1", bracketing(), cpu(0.0, 50.0, 77.5)),
                resource(ResourceType.KRONOS_VM, "kronos-vm", bracketing(), cpu(10.0, 12.0, 11.0)));
    }

    private static OfficialStatus assess(RunRecord run, MonitoringResult result) {
        return OfficialRecords.assess(run, executions(), Optional.of(request()), Optional.ofNullable(result), NOW);
    }

    @Test
    @DisplayName("a valid FAIL with complete evidence is a complete official benchmark, and the verdict stays FAIL")
    void failWithCompleteEvidence() {
        RunRecord run = finished(Verdict.FAIL, REQUIRED);
        OfficialStatus status = assess(run, complete());
        assertThat(status.record()).isEqualTo(RecordStatus.COMPLETE);
        assertThat(status.evidence()).isEqualTo(EvidenceStatus.COMPLETE);
        assertThat(status.reasons()).isEmpty();
        assertThat(run.status().verdict()).isEqualTo(Verdict.FAIL);
    }

    @Test
    @DisplayName("a run that the readiness gate kept from starting is never a complete official record")
    void readinessGate() {
        RunRecord run = run(Preset.SUSTAINED, RunState.NOT_STARTED, null,
                "MONITORING_NOT_READY: the monitor has not confirmed that it can read the application. Nothing was sent",
                REQUIRED);
        OfficialStatus status = OfficialRecords.assess(run, List.of(), Optional.of(request()), Optional.empty(), NOW);
        assertThat(status.record()).isEqualTo(RecordStatus.NOT_EXECUTED);
        assertThat(status.reasons()).singleElement().asString().contains("MONITORING_NOT_READY");

        RunRecord withoutSpec = run(null, RunState.NOT_STARTED, null, "MONITORING_NOT_READY: …", REQUIRED);
        assertThat(OfficialRecords.assess(withoutSpec, List.of(), Optional.of(request()), Optional.empty(), NOW)
                .record()).as("the worker wrote no run spec, so the preset is unknown").isEqualTo(RecordStatus.NOT_EXECUTED);
        RunRecord trialWithoutSpec = run(null, RunState.NOT_STARTED, null, "Cancelled",
                EvidenceDecision.notRequired(EvidenceDecision.Basis.NOT_OFFICIAL));
        assertThat(OfficialRecords.assess(trialWithoutSpec, List.of(), Optional.empty(), Optional.empty(), NOW)
                .record()).isEqualTo(RecordStatus.NOT_OFFICIAL);

        RunRecord withoutEvidence = run(Preset.SUSTAINED, RunState.NOT_STARTED, null, null,
                EvidenceDecision.notRequired(EvidenceDecision.Basis.MONITORING_OFF));
        assertThat(OfficialRecords.assess(withoutEvidence, List.of(), Optional.empty(), Optional.empty(), NOW).record())
                .as("even when no evidence is needed").isEqualTo(RecordStatus.NOT_EXECUTED);
    }

    @Test
    @DisplayName("cancelled, without a verdict or without every measured execution, a run is not executed")
    void notExecuted() {
        assertThat(assess(run(Preset.SUSTAINED, RunState.NOT_STARTED, null, "Cancelled", REQUIRED), complete())
                .record()).isEqualTo(RecordStatus.NOT_EXECUTED);
        assertThat(assess(run(Preset.SUSTAINED, RunState.FINISHED, null, null, REQUIRED), complete()).record())
                .isEqualTo(RecordStatus.NOT_EXECUTED);
        RunRecord finished = finished(Verdict.PASS, REQUIRED);
        assertThat(OfficialRecords.assess(finished, List.of(new MeasuredExecution("sustained-1", null, List.of())),
                Optional.of(request()), Optional.of(complete()), NOW).record()).isEqualTo(RecordStatus.NOT_EXECUTED);
        assertThat(OfficialRecords.executed(finished, executions())).isTrue();
    }

    @Test
    @DisplayName("nothing is decided while a run is queued or running")
    void active() {
        assertThat(assess(run(Preset.SUSTAINED, RunState.RUNNING, null, null, REQUIRED), null)).isNull();
    }

    @Test
    @DisplayName("trials and custom benchmarks are never official; runs without a recorded decision are not assessed")
    void notOfficialAndHistorical() {
        assertThat(assess(run(Preset.TRIAL, RunState.FINISHED, Verdict.PASS, null,
                EvidenceDecision.notRequired(EvidenceDecision.Basis.NOT_OFFICIAL)), null).record())
                .isEqualTo(RecordStatus.NOT_OFFICIAL);
        assertThat(assess(run(Preset.CUSTOM, RunState.FINISHED, Verdict.PASS, null, null), null).evidence())
                .isEqualTo(EvidenceStatus.NOT_ASSESSED);
        OfficialStatus older = assess(finished(Verdict.PASS, null), complete());
        assertThat(older.record()).isEqualTo(RecordStatus.NOT_ASSESSED);
        assertThat(older.evidence()).isEqualTo(EvidenceStatus.NOT_ASSESSED);
    }

    @Test
    @DisplayName("without monitoring, or outside Google Cloud with an approval, an executed run is complete")
    void notRequired() {
        for (EvidenceDecision.Basis basis : List.of(EvidenceDecision.Basis.MONITORING_OFF,
                EvidenceDecision.Basis.OUTSIDE_GOOGLE_CLOUD)) {
            OfficialStatus status = OfficialRecords.assess(finished(Verdict.PASS, EvidenceDecision.notRequired(basis)),
                    executions(), Optional.empty(), Optional.empty(), NOW);
            assertThat(status.record()).isEqualTo(RecordStatus.COMPLETE);
            assertThat(status.evidence()).isEqualTo(EvidenceStatus.NOT_REQUIRED);
            assertThat(status.reasons()).singleElement().asString().contains("no infrastructure evidence");
        }
    }

    @Test
    @DisplayName("evidence still being collected is pending; a withdrawn project or no request is incomplete")
    void pendingAndIncomplete() {
        RunRecord run = finished(Verdict.PASS, REQUIRED);
        assertThat(assess(run, null).record()).isEqualTo(RecordStatus.EVIDENCE_PENDING);
        MonitoringRequest withdrawn = new MonitoringRequest("1", run.runId(), "t", TargetState.WITHDRAWN, TARGET,
                List.of(), true);
        assertThat(OfficialRecords.assess(run, executions(), Optional.of(withdrawn), Optional.of(complete()), NOW)
                .record()).isEqualTo(RecordStatus.EVIDENCE_INCOMPLETE);
        assertThat(OfficialRecords.assess(run, executions(), Optional.empty(), Optional.empty(), NOW).evidence())
                .isEqualTo(EvidenceStatus.INCOMPLETE);
    }

    @Test
    @DisplayName("a missing full minute, snapshot, metric, resource or generator sample is a gap; zero is a value")
    void gaps() {
        RunRecord sustained = finished(Verdict.PASS, REQUIRED);
        assertThat(OfficialRecords.gaps(sustained, executions(), complete())).isEmpty();

        MonitoringResult minute = result(NOW, resource(ResourceType.CLOUD_RUN, "cloud-run-1", bracketing(),
                cpu(0.0, null, 77.5)), resource(ResourceType.KRONOS_VM, "kronos-vm", bracketing(), cpu(1.0, 1.0, 1.0)));
        assertThat(OfficialRecords.gaps(sustained, executions(), minute)).singleElement().asString()
                .isEqualTo("Cloud Run service 1, sustained-1: CPU per instance, mean has no value for a full minute of "
                        + "the measured load");
        assertThat(OfficialRecords.gaps(with(workloads("RACE")), executions(), minute)).as("the race is context only")
                .isEmpty();

        MonitoringResult before = result(NOW, resource(ResourceType.CLOUD_RUN, "cloud-run-1",
                List.of(bracketing().get(1)), cpu(0.0, 1.0, 1.0)),
                resource(ResourceType.KRONOS_VM, "kronos-vm", List.of(bracketing().get(0)), cpu(1.0, 1.0, 1.0)));
        assertThat(OfficialRecords.gaps(sustained, executions(), before)).containsExactly(
                "Cloud Run service 1: no configuration from before the load",
                ResourceType.KRONOS_VM.label() + ": no configuration from after the load");

        MonitoringResult missing = result(NOW, resource(ResourceType.CLOUD_RUN, "cloud-run-1", bracketing(),
                cpu().missing(MissingReason.NO_DATA)));
        assertThat(OfficialRecords.gaps(sustained, executions(), missing)).containsExactly(
                "The load generator of Kronos was not measured",
                "Cloud Run service 1, sustained-1: CPU per instance, mean is missing (NO_DATA)");

        List<MeasuredExecution> silent = List.of(new MeasuredExecution("sustained-1", TIMING, List.of()));
        assertThat(OfficialRecords.gaps(sustained, silent, complete()))
                .containsExactly("sustained-1: no samples of the load generator");
        assertThat(String.join(" ", OfficialRecords.gaps(sustained, silent, missing))).doesNotContain("private");
    }

    @Test
    @DisplayName("Redis without measurements or configuration is no gap; the same for Cloud SQL is one")
    void optionalResource() {
        RunRecord sustained = finished(Verdict.PASS, REQUIRED);
        Metric denied = cpu().missing(MissingReason.NO_PERMISSION);
        ResourceResult service = complete().resources().getFirst();
        ResourceResult kronos = complete().resources().getLast();
        MonitoringResult cache = result(NOW, service, resource(ResourceType.REDIS, "redis-1", List.of(), denied), kronos);
        assertThat(OfficialRecords.gaps(sustained, executions(), cache)).isEmpty();
        assertThat(assess(finished(Verdict.PASS, REQUIRED), cache).record()).isEqualTo(RecordStatus.COMPLETE);

        MonitoringResult database =
                result(NOW, service, resource(ResourceType.CLOUD_SQL, "cloud-sql-1", List.of(), denied), kronos);
        assertThat(OfficialRecords.gaps(sustained, executions(), database)).containsExactly(
                "Cloud SQL instance 1: no configuration from before the load",
                "Cloud SQL instance 1: no configuration from after the load",
                "Cloud SQL instance 1, sustained-1: CPU per instance, mean is missing (NO_PERMISSION)");
    }

    @Test
    @DisplayName("a run from before Redis became optional keeps its record: there missing measurements of Redis are a gap")
    void recordFromBefore() {
        ResourceResult redis = resource(ResourceType.REDIS, "redis-1", bracketing(),
                cpu().missing(MissingReason.NO_PERMISSION));
        Instant late = TIMING.loadEndedAt().plus(OfficialRecords.RETRY_FOR);
        MonitoringResult result = result(late, complete().resources().getFirst(), redis,
                complete().resources().getLast());

        OfficialStatus before = assess(finished(Verdict.PASS, BEFORE), result);
        assertThat(before.record()).isEqualTo(RecordStatus.EVIDENCE_INCOMPLETE);
        assertThat(before.reasons()).containsExactly(
                ResourceType.REDIS.label() + " 1, sustained-1: CPU per instance, mean is missing (NO_PERMISSION)");
        assertThat(assess(finished(Verdict.PASS, BEFORE), complete()).record()).isEqualTo(RecordStatus.COMPLETE);
        assertThat(assess(finished(Verdict.PASS, REQUIRED), result).record()).isEqualTo(RecordStatus.COMPLETE);
        assertThat(InfrastructureReport.resources(finished(Verdict.PASS, BEFORE), request(), result, false))
                .extracting(Resource::optional).as("the report does not call it optional there").containsExactly(false, false);
        assertThat(InfrastructureReport.resources(finished(Verdict.PASS, REQUIRED), request(), result, false))
                .extracting(Resource::optional).containsExactly(false, true);

        String stored = JsonMappers.standard().writeValueAsString(REQUIRED);
        assertThat(JsonMappers.standard().readValue(stored, EvidenceDecision.class)).as(stored).isEqualTo(REQUIRED);
        assertThat(JsonMappers.standard().writeValueAsString(BEFORE)).doesNotContain("kinds");
    }

    @Test
    @DisplayName("with several executions each one needs a reading before and after it; a repeated reading counts")
    void snapshotsPerExecution() {
        Instant secondStart = TIMING.loadEndedAt().plusSeconds(120);
        LoadTiming second = new LoadTiming(secondStart, secondStart.plusSeconds(3), secondStart.plusSeconds(183),
                secondStart.plusSeconds(185));
        GeneratorSample sample = new GeneratorSample(START.plusSeconds(8).toEpochMilli(), 12.5, null, 3.5, 90.0, 10L,
                20L, 0L, 0L, 5L);
        List<MeasuredExecution> two = List.of(new MeasuredExecution("sustained-1", TIMING, List.of(new Second(5, sample))),
                new MeasuredExecution("sustained-2", second, List.of(new Second(5, sample))));
        RunRecord run = with(JsonMappers.standard().readTree(
                "[{\"id\": \"sustained-1\", \"type\": \"SUSTAINED\"}, {\"id\": \"sustained-2\", \"type\": \"SUSTAINED\"}]"));
        Snapshot before = new Snapshot(START.minusSeconds(60), null, List.of());
        Snapshot after = new Snapshot(second.loadEndedAt().plusSeconds(60), null, List.of());

        assertThat(OfficialRecords.gaps(run, two, bothExecutions(List.of(before, after)))).containsExactly(
                "Cloud Run service 1: no configuration between sustained-1 and sustained-2",
                ResourceType.KRONOS_VM.label() + ": no configuration between sustained-1 and sustained-2");
        Snapshot duringLoad = before.readAgain(secondStart.plusSeconds(10));
        assertThat(OfficialRecords.gaps(run, two, bothExecutions(List.of(duringLoad, after))))
                .as("a reading during the next load is not before it").hasSize(2);
        Snapshot between = before.readAgain(TIMING.loadEndedAt().plusSeconds(30));
        assertThat(OfficialRecords.gaps(run, two, bothExecutions(List.of(between, after)))).isEmpty();
        assertThat(OfficialRecords.gaps(run, two, bothExecutions(List.of(between)))).containsExactly(
                "Cloud Run service 1: no configuration from after the load",
                ResourceType.KRONOS_VM.label() + ": no configuration from after the load");
    }

    private static MonitoringResult bothExecutions(List<Snapshot> snapshots) {
        List<ExecutionMetrics> metrics = List.of(new ExecutionMetrics("sustained-1", List.of(cpu(1.0, 1.0, 1.0))),
                new ExecutionMetrics("sustained-2", List.of(cpu(1.0, 1.0, 1.0))));
        return result(NOW, new ResourceResult("cloud-run-1", ResourceType.CLOUD_RUN, "private-project-1",
                "private-service", null, snapshots, null, metrics),
                new ResourceResult("kronos-vm", ResourceType.KRONOS_VM, null, null, null, snapshots, null, metrics));
    }

    @Test
    @DisplayName("missing evidence is asked for again every 6 hours for 7 days after the load, then it is incomplete")
    void retries() {
        RunRecord run = finished(Verdict.PASS, REQUIRED);
        MonitoringResult gap = result(NOW, resource(ResourceType.CLOUD_RUN, "cloud-run-1", bracketing(),
                cpu(0.0, null, 1.0)), resource(ResourceType.KRONOS_VM, "kronos-vm", bracketing(), cpu(1.0, 1.0, 1.0)));
        OfficialStatus pending = assess(run, gap);
        assertThat(pending.record()).isEqualTo(RecordStatus.EVIDENCE_PENDING);
        assertThat(pending.nextAttemptAt()).isEqualTo(NOW.plus(OfficialRecords.RETRY_EVERY));
        assertThat(pending.reasons()).hasSize(1);

        Instant late = TIMING.loadEndedAt().plus(OfficialRecords.RETRY_FOR).minus(Duration.ofHours(1));
        MonitoringResult lastAttempt = result(late, gap.resources().toArray(ResourceResult[]::new));
        OfficialStatus incomplete = OfficialRecords.assess(run, executions(), Optional.of(request()),
                Optional.of(lastAttempt), late);
        assertThat(incomplete.record()).isEqualTo(RecordStatus.EVIDENCE_INCOMPLETE);
        assertThat(incomplete.nextAttemptAt()).isNull();
        assertThat(OfficialRecords.nextRetry(executions(), gap, NOW.plus(Duration.ofDays(1))))
                .as("an overdue attempt is due now").isEqualTo(NOW.plus(Duration.ofDays(1)));
    }
}

package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.core.validator.OfficialPrice;
import com.kronos.benchmark.portal.dto.request.StartRunRequest;
import com.kronos.benchmark.portal.dto.response.CleanupState;
import com.kronos.benchmark.portal.dto.response.PendingCleanup;
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.dto.response.RunProgress;
import com.kronos.benchmark.portal.dto.response.RunSummary;
import com.kronos.benchmark.portal.dto.response.WorkerResponse;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.BatchMarker;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.repository.RunRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Asks the worker to start and stop benchmarks, and shows what it has written. The worker decides everything else. */
@Service
public class RunService {

    private final RunRepository runs;
    private final ApplicationService applications;
    private final Clock clock;

    RunService(RunRepository runs, ApplicationService applications, Clock clock) {
        this.runs = runs;
        this.applications = applications;
        this.clock = clock;
    }

    public WorkerResponse worker() {
        Optional<Heartbeat> worker = freshHeartbeat();
        String active = worker.map(Heartbeat::runId).or(runs::activeRun).orElse(null);
        return new WorkerResponse(worker.isPresent(), active, runs.blockedApplications(),
                runs.heartbeat().map(Heartbeat::updatedAt).orElse(null), pendingCleanups());
    }

    public List<RunSummary> findAll() {
        Map<String, PendingCleanup> pending = pendingByRun();
        return runs.findAll().stream().map(run -> summary(run, pending)).toList();
    }

    public RunProgress find(String runId) {
        RunRecord run = record(runId);
        RunStatus status = run.status();
        Map<String, PendingCleanup> pending = pendingByRun();
        RunSummary summary = summary(run, pending);
        boolean active = summary.state() == RunSummary.State.QUEUED || summary.state() == RunSummary.State.RUNNING;
        Optional<Heartbeat> heartbeat = runs.heartbeat();
        boolean fresh = freshHeartbeat().isPresent();
        int number = status == null ? 0 : status.executionNumber();
        int current = loadSeconds(run.workloads(), number - 1);
        Instant loadEnd = status != null && status.stage() == RunStatus.Stage.EXECUTE && current > 0
                ? status.updatedAt().plusSeconds(current) : null;
        return new RunProgress(summary,
                status == null ? null : status.stage(),
                status == null ? null : status.executionId(),
                number,
                status == null ? 0 : status.executionCount(),
                status == null ? null : status.updatedAt(),
                !active || !run.queued() || fresh,
                runs.isCancelRequested(runId),
                active && run.queued(),
                status == null ? null : status.detail(),
                liveness(summary.state(), run.queued(), fresh),
                heartbeat.map(Heartbeat::updatedAt).orElse(null),
                current,
                totalLoadSeconds(run.workloads()),
                loadEnd,
                run.settlement(),
                pending.get(runId));
    }

    /**
     * Running, waiting or without a sign of life. A run of the command line has no heartbeat of its own; its status file
     * is all there is, so it counts as running.
     */
    private static RunProgress.Liveness liveness(RunSummary.State state, boolean requested, boolean fresh) {
        return switch (state) {
            case QUEUED -> fresh ? RunProgress.Liveness.WAITING : RunProgress.Liveness.DISCONNECTED;
            case RUNNING -> !requested || fresh ? RunProgress.Liveness.RUNNING : RunProgress.Liveness.DISCONNECTED;
            case FINISHED, NOT_STARTED -> null;
        };
    }

    /** Warm-up and measured time of one execution as the worker planned it. A race has no measured time. */
    private static int loadSeconds(JsonNode workloads, int index) {
        if (workloads == null || !workloads.isArray() || index < 0 || index >= workloads.size()) {
            return 0;
        }
        JsonNode workload = workloads.get(index);
        int measured = "RACE".equals(workload.path("type").asString()) ? 0 : workload.path("durationSeconds").asInt();
        return workload.path("warmUpSeconds").asInt() + measured;
    }

    private static int totalLoadSeconds(JsonNode workloads) {
        int total = 0;
        for (int i = 0; workloads != null && workloads.isArray() && i < workloads.size(); i++) {
            total += loadSeconds(workloads, i);
        }
        return total;
    }

    /**
     * Test data that stands in the way of a run of this application: kept or left over by the same application, or by
     * any application at the same address. The worker applies the same rule; this is for the question before the start.
     */
    public List<PendingCleanup> inTheWay(String applicationId) {
        String address = applications.baseUrl(applicationId);
        String active = runs.activeRun().orElse("");
        return pendingCleanups().stream()
                .filter(pending -> !pending.runId().equals(active))
                .filter(pending -> pending.applicationId().equals(applicationId)
                        || (!address.isEmpty() && pending.baseUrl().equals(address)))
                .toList();
    }

    /** One after another, so that two quick clicks cannot start two benchmarks. */
    public synchronized RunProgress start(StartRunRequest request) {
        RunOptions options = request.toRunOptions();
        ConfigurationReader.Loaded application = applications.requireReady(request.applicationId());
        try {
            Workloads.of(request.preset(), options);
            OfficialPrice.check(request.preset(), application.configuration().money());
        } catch (InvalidOptionsException e) {
            throw PortalException.invalid("INVALID_OPTIONS", e.getMessage());
        } catch (InvalidConfigurationException e) {
            throw PortalException.invalidConfiguration("This preset cannot run with the configuration", e.issues());
        }
        refuseWhilePaused();
        if (freshHeartbeat().isEmpty()) {
            throw PortalException.conflict("NO_WORKER", "No worker is running. Start it with: docker compose up -d runner");
        }
        if (runs.hasRequests()) {
            throw PortalException.conflict("BUSY", "Another benchmark is waiting or running. Only one can run at a time");
        }
        List<String> withoutConsent = inTheWay(request.applicationId()).stream()
                .filter(pending -> pending.state() != CleanupState.LEFTOVER)
                .flatMap(pending -> pending.batchIds().stream())
                .filter(batchId -> !request.cleanUpFirst().contains(batchId))
                .toList();
        if (!withoutConsent.isEmpty()) {
            throw PortalException.conflict("PENDING_CLEANUP", "Test data of an earlier run is kept at this target ("
                    + String.join(", ", withoutConsent) + "). Clean it up first, or agree to its cleanup before the start");
        }
        Instant now = clock.instant();
        String runId = RunIds.create(now);
        runs.request(new RunRequest("1", runId, now, request.preset(), options, application.document(),
                request.cleanUpFirst()));
        return find(runId);
    }

    /**
     * Asks the worker to remove the test data that a finished run has kept, or to try again after a failure. A second
     * request while the first waits changes nothing. Leaving or closing a page never asks for it.
     */
    public synchronized RunProgress cleanUp(String runId) {
        RunProgress progress = find(runId);
        if (progress.pendingCleanup() == null) {
            throw PortalException.conflict("NOTHING_TO_CLEAN",
                    "This run has no test data left, or it is still running");
        }
        refuseWhilePaused();
        if (freshHeartbeat().isEmpty()) {
            throw PortalException.conflict("NO_WORKER", "No worker is running. Start it with: docker compose up -d runner");
        }
        runs.requestCleanup(runId);
        return find(runId);
    }

    /** An update of the shared deployment waits until nothing runs, so that it never interrupts a benchmark. */
    private void refuseWhilePaused() {
        if (runs.isPaused()) {
            throw PortalException.unavailable("MAINTENANCE",
                    "Kronos is being updated. New benchmarks and cleanups are paused; try again in a few minutes");
        }
    }

    /**
     * Replaces the management key. Refused while test data of the application waits at another address, because the
     * key of that address is needed to remove it.
     */
    public synchronized void saveKey(String id, String key) {
        String address = applications.baseUrl(id);
        pendingCleanups().stream()
                .filter(pending -> pending.applicationId().equals(id) && !pending.baseUrl().equals(address))
                .findFirst()
                .ifPresent(pending -> {
                    throw PortalException.conflict("TEST_DATA_LEFT", "Test data of run " + pending.runId()
                            + " is still at " + pending.baseUrl() + ", and Kronos needs the key of that address to "
                            + "remove it. Clean it up first");
                });
        applications.saveKey(id, key);
    }

    /**
     * Deletes a saved application with its key. Reports and evidence stay. This is here because no run of the
     * application may start at the same moment.
     */
    public synchronized void deleteApplication(String id) {
        boolean unfinished = runs.findAll().stream().anyMatch(run -> id.equals(run.applicationId())
                && (run.queued() || state(run) == RunSummary.State.RUNNING
                        || runs.activeRun().filter(run.runId()::equals).isPresent()));
        if (unfinished) {
            throw PortalException.conflict("IN_USE",
                    "A benchmark of this application is waiting or running, or has ended without a result. "
                            + "Wait for its end, or recover it first");
        }
        if (runs.hasOpenBatch(id)) {
            throw PortalException.conflict("TEST_DATA_LEFT",
                    "Test data of an earlier run is not removed yet, and Kronos needs the key to remove it. "
                            + "Clean it up first");
        }
        applications.delete(id);
    }

    public RunProgress cancel(String runId) {
        if (!find(runId).cancellable()) {
            throw PortalException.conflict("NOT_CANCELLABLE",
                    "This run has ended, or it belongs to the command line and has to be stopped there");
        }
        runs.requestCancel(runId);
        return find(runId);
    }

    /** Test data of finished runs, one entry per run. The active run is still working on its own. */
    private List<PendingCleanup> pendingCleanups() {
        String active = runs.activeRun().orElse("");
        Map<String, List<BatchMarker>> byRun = runs.openBatches().stream()
                .filter(batch -> !batch.runId().equals(active))
                .collect(Collectors.groupingBy(BatchMarker::runId, LinkedHashMap::new, Collectors.toList()));
        return byRun.entrySet().stream().map(entry -> pending(entry.getKey(), entry.getValue())).toList();
    }

    private Map<String, PendingCleanup> pendingByRun() {
        return pendingCleanups().stream().collect(Collectors.toMap(PendingCleanup::runId, pending -> pending));
    }

    private PendingCleanup pending(String runId, List<BatchMarker> batches) {
        Optional<BatchMarker> failed = batches.stream().filter(batch -> batch.problem() != null).findFirst();
        CleanupState state = runs.isCleanupRequested(runId) ? CleanupState.CLEANING
                : failed.isPresent() ? CleanupState.FAILED
                : batches.stream().anyMatch(BatchMarker::retained) ? CleanupState.KEPT
                : CleanupState.LEFTOVER;
        BatchMarker first = batches.getFirst();
        return new PendingCleanup(runId, first.applicationId(), first.baseUrl(),
                batches.stream().map(BatchMarker::batchId).toList(), state,
                failed.map(BatchMarker::problem).orElse(null), failed.map(BatchMarker::problemAt).orElse(null));
    }

    public Path result(String runId) {
        return runs.result(runId).orElseThrow(() -> PortalException.notFound("A result of this run"));
    }

    /** Evidence is offered only after the end, because the worker still writes before. */
    public Path evidence(String runId) {
        result(runId);
        return runs.folder(runId);
    }

    /** The response cases the run was started with, to judge its findings against. */
    public RunCases cases(String runId) {
        return applications.cases(record(runId));
    }

    private RunRecord record(String runId) {
        return runs.find(runId).orElseThrow(() -> PortalException.notFound("This run"));
    }

    private Optional<Heartbeat> freshHeartbeat() {
        return runs.heartbeat().filter(heartbeat -> heartbeat.isFresh(clock.instant()));
    }

    private static RunSummary.State state(RunRecord run) {
        RunStatus status = run.status();
        return status == null
                ? (run.queued() ? RunSummary.State.QUEUED : RunSummary.State.RUNNING)
                : RunSummary.State.valueOf(status.state().name());
    }

    private static RunSummary summary(RunRecord run, Map<String, PendingCleanup> pending) {
        RunStatus status = run.status();
        RunSummary.State state = state(run);
        Preset.Category category = run.preset() == null ? null : run.preset().category();
        CleanupState cleanup = state != RunSummary.State.FINISHED ? null
                : pending.containsKey(run.runId()) ? pending.get(run.runId()).state() : CleanupState.CLEAN;
        return new RunSummary(run.runId(), run.applicationId(), run.applicationName(), run.baseUrl(), run.preset(),
                category, run.requestedAt(), state, status == null ? null : status.verdict(),
                category == Preset.Category.OFFICIAL, size(run.workloads()), cleanup);
    }

    /**
     * The size of the run as the worker planned it, for example "50 users, 20 per second for 15 s, mix 70/20/10".
     * Files written before Phase 4.2 have no mix: a race then was reservations only, and a constant load 70/20/10.
     * Null before the worker has planned the run.
     */
    static String size(JsonNode workloads) {
        if (workloads == null || !workloads.isArray() || workloads.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        String sustained = null;
        int executions = 0;
        for (JsonNode workload : workloads) {
            if ("RACE".equals(workload.path("type").asString())) {
                parts.add("race of " + workload.path("users").asInt() + " users");
                continue;
            }
            JsonNode mix = workload.path("mix");
            String text = workload.path("users").asInt() + " users, " + workload.path("ratePerSecond").asInt()
                    + " per second for " + workload.path("durationSeconds").asInt() + " s, mix "
                    + shares(mix);
            if (sustained != null && !sustained.equals(text)) {
                parts.add(executions(executions, sustained));
                executions = 0;
            }
            sustained = text;
            executions++;
        }
        if (sustained != null) {
            parts.add(executions(executions, sustained));
        }
        return String.join("; then ", parts);
    }

    /** In the order of the file, which the worker writes in the order of the benchmark. */
    private static String shares(JsonNode mix) {
        Stream<?> shares = mix.isObject() ? mix.values().stream()
                : ParkingBenchmark.STANDARD_MIX.shares().values().stream();
        return shares.map(String::valueOf).collect(Collectors.joining("/"));
    }

    private static String executions(int count, String size) {
        return count == 1 ? size : count + " executions of " + size;
    }
}

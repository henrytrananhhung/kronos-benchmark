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
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.dto.response.RunProgress;
import com.kronos.benchmark.portal.dto.response.RunSummary;
import com.kronos.benchmark.portal.dto.response.WorkerResponse;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.repository.RunRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
        return new WorkerResponse(worker.isPresent(), active, runs.blockedApplications());
    }

    public List<RunSummary> findAll() {
        return runs.findAll().stream().map(RunService::summary).toList();
    }

    public RunProgress find(String runId) {
        RunRecord run = record(runId);
        RunStatus status = run.status();
        RunSummary summary = summary(run);
        boolean active = summary.state() == RunSummary.State.QUEUED || summary.state() == RunSummary.State.RUNNING;
        return new RunProgress(summary,
                status == null ? null : status.stage(),
                status == null ? null : status.executionId(),
                status == null ? 0 : status.executionNumber(),
                status == null ? 0 : status.executionCount(),
                status == null ? null : status.updatedAt(),
                !active || !run.queued() || freshHeartbeat().isPresent(),
                runs.isCancelRequested(runId),
                active && run.queued(),
                status == null ? null : status.detail());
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
        if (freshHeartbeat().isEmpty()) {
            throw PortalException.conflict("NO_WORKER", "No worker is running. Start it with: docker compose up -d runner");
        }
        if (runs.hasRequests()) {
            throw PortalException.conflict("BUSY", "Another benchmark is waiting or running. Only one can run at a time");
        }
        Instant now = clock.instant();
        String runId = RunIds.create(now);
        runs.request(new RunRequest("1", runId, now, request.preset(), options, application.document()));
        return find(runId);
    }

    /**
     * Deletes a saved application with its key. Reports and evidence stay. This is here because no run of the
     * application may start at the same moment.
     */
    public synchronized void deleteApplication(String id) {
        boolean unfinished = runs.findAll().stream().anyMatch(run -> id.equals(run.applicationId())
                && (run.queued() || summary(run).state() == RunSummary.State.RUNNING
                        || runs.activeRun().filter(run.runId()::equals).isPresent()));
        if (unfinished) {
            throw PortalException.conflict("IN_USE",
                    "A benchmark of this application is waiting or running, or has ended without a result. "
                            + "Wait for its end, or recover it first");
        }
        if (runs.hasOpenBatch(id)) {
            throw PortalException.conflict("TEST_DATA_LEFT",
                    "Test data of an earlier run is not removed yet, and Kronos needs the key to remove it. "
                            + "Start the recovery first");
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

    private static RunSummary summary(RunRecord run) {
        RunStatus status = run.status();
        RunSummary.State state = status == null
                ? (run.queued() ? RunSummary.State.QUEUED : RunSummary.State.RUNNING)
                : RunSummary.State.valueOf(status.state().name());
        Preset.Category category = run.preset() == null ? null : run.preset().category();
        return new RunSummary(run.runId(), run.applicationId(), run.applicationName(), run.preset(), category,
                run.requestedAt(), state, status == null ? null : status.verdict(),
                category == Preset.Category.OFFICIAL, size(run.workloads()));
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

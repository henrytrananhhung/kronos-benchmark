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
import com.kronos.benchmark.portal.dto.response.ApplicationAccess;
import com.kronos.benchmark.portal.dto.response.CleanupState;
import com.kronos.benchmark.portal.dto.response.InfrastructureResponse;
import com.kronos.benchmark.portal.dto.response.PendingCleanup;
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.dto.response.RunProgress;
import com.kronos.benchmark.portal.dto.response.RunSummary;
import com.kronos.benchmark.portal.dto.response.WorkerResponse;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.BatchMarker;
import com.kronos.benchmark.portal.model.RunOwnership;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.model.Visibility;
import com.kronos.benchmark.portal.repository.AccessRepository;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.security.CurrentUser;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Asks the worker to start and stop benchmarks, and shows what it has written. The worker decides everything else.
 *
 * <p>A run belongs to the owner of its application. Only that person and administrators may follow, stop and clean it
 * up. Others can read its report once it is shared; a run that they may not read does not exist for them.
 */
@Service
public class RunService {

    private static final Logger LOG = LoggerFactory.getLogger(RunService.class);

    private final RunRepository runs;
    private final ApplicationService applications;
    private final AccessRepository access;
    private final MonitoringService monitoring;
    private final Clock clock;

    RunService(RunRepository runs, ApplicationService applications, AccessRepository access,
            MonitoringService monitoring, Clock clock) {
        this.runs = runs;
        this.applications = applications;
        this.access = access;
        this.monitoring = monitoring;
        this.clock = clock;
    }

    /**
     * Everybody learns that Kronos is busy. Who may run the application of that run, or follow the run, also learns
     * which application it is and how far it is; only who may see the run learns its ID.
     */
    public WorkerResponse worker(CurrentUser user) {
        Optional<Heartbeat> worker = freshHeartbeat();
        Optional<String> active = worker.map(Heartbeat::runId).or(runs::activeRun);
        List<PendingCleanup> pending = pendingCleanups().stream().filter(entry -> manages(entry, user)).toList();
        boolean busy = active.isPresent() || runs.hasRequests();
        return new WorkerResponse(worker.isPresent(), busy,
                active.filter(runId -> managesRun(runId, user)).orElse(null),
                pending.stream().map(PendingCleanup::applicationId).distinct().toList(),
                runs.heartbeat().map(Heartbeat::updatedAt).orElse(null), pending,
                busy ? busyWith(active, user) : null);
    }

    /** The active run, or else the oldest waiting one, when the person may run its application or follow it. */
    private WorkerResponse.BusyWith busyWith(Optional<String> active, CurrentUser user) {
        Optional<RunRecord> run = active.flatMap(runs::find).or(() -> runs.findAll().stream()
                .filter(RunRecord::queued).reduce((newer, older) -> older));
        return run.filter(found -> managesRun(found, user) || applications.mayUse(found.applicationId(), user))
                .map(found -> {
                    RunStatus status = found.status();
                    boolean running = status != null && status.state() == RunStatus.State.RUNNING;
                    return new WorkerResponse.BusyWith(found.runId(), found.applicationId(), found.applicationName(),
                            found.preset(), found.requestedAt(), !running,
                            user.email().equals(found.ownership().startedBy()),
                            user.manages(found.ownership().owner()) ? found.ownership().startedBy() : null,
                            running && status.stage() != null ? status.stage().name() : null,
                            running ? status.executionNumber() : 0, running ? status.executionCount() : 0);
                })
                .orElse(null);
    }

    public List<RunSummary> findAll(CurrentUser user) {
        Map<String, PendingCleanup> pending = pendingByRun();
        return runs.findAll().stream().filter(run -> canRead(run, user)).map(run -> summary(run, pending, user))
                .toList();
    }

    /** Who may not manage the run but read its shared report gets its summary and nothing about its work. */
    public RunProgress find(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        if (!managesRun(run, user)) {
            return new RunProgress(summary(run, Map.of(), user), null, null, 0, 0, null, true, false, false, null, null,
                    null, 0, 0, null, null, null);
        }
        RunStatus status = run.status();
        Map<String, PendingCleanup> pending = pendingByRun();
        RunSummary summary = summary(run, pending, user);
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
     * Only data that the person may clean up is named.
     */
    public List<PendingCleanup> inTheWay(String applicationId, CurrentUser user) {
        return allInTheWay(applicationId, user).stream().filter(pending -> manages(pending, user)).toList();
    }

    private List<PendingCleanup> allInTheWay(String applicationId, CurrentUser user) {
        String address = applications.baseUrl(applicationId, user);
        String active = runs.activeRun().orElse("");
        return pendingCleanups().stream()
                .filter(pending -> !pending.runId().equals(active))
                .filter(pending -> pending.applicationId().equals(applicationId)
                        || (!address.isEmpty() && pending.baseUrl().equals(address)))
                .toList();
    }

    /** One after another, so that two quick clicks cannot start two benchmarks. */
    public synchronized RunProgress start(StartRunRequest request, CurrentUser user) {
        RunOptions options = request.toRunOptions();
        ApplicationService.Ready ready = applications.requireReady(request.applicationId(), user);
        ConfigurationReader.Loaded application = ready.configuration();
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
        List<PendingCleanup> inTheWay = allInTheWay(request.applicationId(), user);
        if (!inTheWay.stream().allMatch(pending -> manages(pending, user))) {
            throw PortalException.conflict("KEPT_BY_SOMEBODY_ELSE", "Test data of somebody else's benchmark is still at "
                    + "this address, so no benchmark can start. Ask the owner of the application or a Kronos "
                    + "administrator to clean it up");
        }
        refuseOverLimit(user);
        List<String> withoutConsent = inTheWay.stream()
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
        // First, so that the run has its owner from its first moment on.
        runs.saveOwnership(runId, RunOwnership.of(ready.owner(), user.email(), now));
        runs.request(new RunRequest("1", runId, now, request.preset(), options, application.document(),
                request.cleanUpFirst()));
        monitoring.runStarted(runId, request.applicationId(), ready.owner());
        return find(runId, user);
    }

    /** An optional limit for participants, set by an administrator. There is none unless it is set. */
    private void refuseOverLimit(CurrentUser user) {
        Integer limit = user.admin() ? null : access.load().maxRunsPerDay();
        if (limit != null && runs.countStartedBy(user.email(), clock.instant().minus(Duration.ofDays(1))) >= limit) {
            throw PortalException.conflict("RUN_LIMIT", "You have started " + limit
                    + " benchmarks within 24 hours, which is the limit of this Kronos. Try again later, or ask an "
                    + "administrator");
        }
    }

    /**
     * Asks the worker to remove the test data that a finished run has kept, or to try again after a failure. A second
     * request while the first waits changes nothing. Leaving or closing a page never asks for it.
     */
    public synchronized RunProgress cleanUp(String runId, CurrentUser user) {
        managed(runId, user);
        RunProgress progress = find(runId, user);
        if (progress.pendingCleanup() == null) {
            throw PortalException.conflict("NOTHING_TO_CLEAN",
                    "This run has no test data left, or it is still running");
        }
        refuseWhilePaused();
        if (freshHeartbeat().isEmpty()) {
            throw PortalException.conflict("NO_WORKER", "No worker is running. Start it with: docker compose up -d runner");
        }
        runs.requestCleanup(runId);
        return find(runId, user);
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
    public synchronized void saveKey(String id, String key, CurrentUser user) {
        applications.requireManaged(id, user);
        String address = applications.baseUrl(id, user);
        pendingCleanups().stream()
                .filter(pending -> pending.applicationId().equals(id) && !pending.baseUrl().equals(address))
                .findFirst()
                .ifPresent(pending -> {
                    throw PortalException.conflict("TEST_DATA_LEFT", "Test data of run " + pending.runId()
                            + " is still at " + pending.baseUrl() + ", and Kronos needs the key of that address to "
                            + "remove it. Clean it up first");
                });
        applications.saveKey(id, key, user);
    }

    /**
     * Deletes a saved application with its key. Reports and evidence stay. This is here because no run of the
     * application may start at the same moment.
     */
    public synchronized void deleteApplication(String id, CurrentUser user) {
        // Refuses whoever may not manage the application, before anything is said about its runs.
        applications.requireManaged(id, user);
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
        applications.delete(id, user);
        monitoring.applicationDeleted(id);
    }

    /** Who may run the application besides its owner. Only for those who manage it, and only in a shared deployment. */
    public ApplicationAccess access(String id, CurrentUser user) {
        return applications.access(id, participants(), user);
    }

    /** Under the lock of {@link #start}, so that a start never interleaves with a change of access. */
    public synchronized ApplicationAccess grantAccess(String id, String email, CurrentUser user) {
        return applications.grant(id, normalized(email), participants(), user);
    }

    /**
     * Under the lock of {@link #start}: once the answer is there, this person cannot start a new run. Runs that the person
     * started already go on, and stay theirs to follow, clean up and read.
     */
    public synchronized ApplicationAccess revokeAccess(String id, String email, CurrentUser user) {
        return applications.revoke(id, normalized(email), participants(), user);
    }

    private Set<String> participants() {
        return access.load().participants();
    }

    private static String normalized(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Takes effect at once, also for a page that somebody else has open. Only the owner of the application and
     * administrators decide it, not somebody who was only allowed to run the application.
     */
    public synchronized RunProgress setVisibility(String runId, Visibility visibility, CurrentUser user) {
        RunRecord run = managed(runId, user);
        if (!user.manages(run.ownership().owner())) {
            throw PortalException.forbidden("Only the owner of the application or an administrator can share this report");
        }
        runs.saveOwnership(runId, run.ownership().with(visibility));
        return find(runId, user);
    }

    /**
     * Deletes the report and the evidence of one run, for administrators only. Never while the worker may still write
     * files of the run, and never while its test data may still exist, because the evidence is needed to remove it. This
     * neither cleans up anything nor touches the application, its key or another run.
     */
    public synchronized void delete(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        if (!user.admin()) {
            throw PortalException.forbidden("Only an administrator can delete reports");
        }
        RunSummary.State state = state(run);
        boolean ended = state == RunSummary.State.FINISHED || state == RunSummary.State.NOT_STARTED;
        boolean worked = Stream.of(runs.activeRun(), freshHeartbeat().map(Heartbeat::runId))
                .flatMap(Optional::stream).anyMatch(runId::equals);
        if (!ended || run.queued() || worked) {
            throw PortalException.conflict("RUN_ACTIVE", "This run is waiting or running, or it has ended without a "
                    + "result. Its report can be deleted only after its end");
        }
        if (runs.isCleanupRequested(runId)
                || runs.openBatches().stream().anyMatch(batch -> batch.runId().equals(runId))) {
            throw PortalException.conflict("TEST_DATA_LEFT", "Test data of this run is still in the application, or its "
                    + "cleanup is not finished. Clean it up first. The report stays until then");
        }
        LOG.info("{} deletes the report of run {} ({})", user.email(), runId, run.applicationId());
        runs.delete(runId, run.ownership().deleted(user.email(), clock.instant()));
        monitoring.runDeleted(runId);
    }

    public RunProgress cancel(String runId, CurrentUser user) {
        managed(runId, user);
        if (!find(runId, user).cancellable()) {
            throw PortalException.conflict("NOT_CANCELLABLE",
                    "This run has ended, or it belongs to the command line and has to be stopped there");
        }
        runs.requestCancel(runId);
        return find(runId, user);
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

    /** The file of the worker for those who manage the run, and its permitted part for everybody else. */
    public Resource result(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        Path file = resultFile(runId);
        return managesRun(run, user) ? new FileSystemResource(file)
                : new ByteArrayResource(SharedResult.of(file));
    }

    private Path resultFile(String runId) {
        return runs.result(runId).orElseThrow(() -> PortalException.notFound("A result of this run"));
    }

    /**
     * Evidence is offered only after the end, because the worker still writes before. It is never shared, and it holds
     * the setup of the application, so somebody who only started the run reads its report but not this.
     */
    public Path evidence(String runId, CurrentUser user) {
        if (!user.manages(managed(runId, user).ownership().owner())) {
            throw PortalException.forbidden("The evidence contains the setup of the application. Only its owner or an "
                    + "administrator can download it");
        }
        resultFile(runId);
        return runs.folder(runId);
    }

    /** What the infrastructure did during the run, for everybody who may read the report. Names only for its owner. */
    public InfrastructureResponse infrastructure(String runId, CurrentUser user) {
        return monitoring.infrastructure(readable(runId, user), user);
    }

    /** Collects the measurements once more, for whoever manages the run. The benchmark is not repeated. */
    public InfrastructureResponse collectInfrastructure(String runId, CurrentUser user) {
        return monitoring.collectAgain(managed(runId, user), user);
    }

    /** The response cases the run was started with, to judge its findings against. */
    public RunCases cases(String runId, CurrentUser user) {
        return applications.cases(managed(runId, user));
    }

    /** A shared run can be read by others only when it has a report. */
    private static boolean canRead(RunRecord run, CurrentUser user) {
        return managesRun(run, user)
                || run.ownership().visibility() == Visibility.SHARED && state(run) == RunSummary.State.FINISHED;
    }

    private RunRecord readable(String runId, CurrentUser user) {
        return runs.find(runId).filter(run -> canRead(run, user))
                .orElseThrow(() -> PortalException.notFound("This run"));
    }

    private RunRecord managed(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        if (!managesRun(run, user)) {
            throw PortalException.forbidden("This report was shared with you for reading only");
        }
        return run;
    }

    /** The owner of the application, administrators and who started the run, also after a shared access has ended. */
    private static boolean managesRun(RunRecord run, CurrentUser user) {
        return user.managesRun(run.ownership().owner(), run.ownership().startedBy());
    }

    private boolean managesRun(String runId, CurrentUser user) {
        return user.admin() || runs.find(runId).filter(run -> managesRun(run, user)).isPresent();
    }

    private boolean manages(PendingCleanup pending, CurrentUser user) {
        return managesRun(pending.runId(), user);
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

    private static RunSummary summary(RunRecord run, Map<String, PendingCleanup> pending, CurrentUser user) {
        boolean managed = managesRun(run, user);
        RunStatus status = run.status();
        RunSummary.State state = state(run);
        Preset.Category category = run.preset() == null ? null : run.preset().category();
        CleanupState cleanup = !managed || state != RunSummary.State.FINISHED ? null
                : pending.containsKey(run.runId()) ? pending.get(run.runId()).state() : CleanupState.CLEAN;
        return new RunSummary(run.runId(), run.applicationId(), run.applicationName(),
                managed ? run.baseUrl() : null, run.preset(),
                category, run.requestedAt(), state, status == null ? null : status.verdict(),
                category == Preset.Category.OFFICIAL, size(run.workloads()), cleanup,
                run.ownership().owner(), run.ownership().visibility(), managed,
                managed ? run.ownership().startedBy() : null, user.manages(run.ownership().owner()));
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

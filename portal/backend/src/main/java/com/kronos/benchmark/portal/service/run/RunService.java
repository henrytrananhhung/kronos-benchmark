package com.kronos.benchmark.portal.service.run;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.mapper.LoadedConfiguration;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.PresetCategory;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStage;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.portal.dto.application.ApplicationAccess;
import com.kronos.benchmark.portal.dto.monitoring.InfrastructureResponse;
import com.kronos.benchmark.portal.dto.run.CleanupState;
import com.kronos.benchmark.portal.dto.run.PendingCleanup;
import com.kronos.benchmark.portal.dto.run.RunCases;
import com.kronos.benchmark.portal.dto.run.RunProgress;
import com.kronos.benchmark.portal.dto.run.RunSummary;
import com.kronos.benchmark.portal.dto.run.StartCondition;
import com.kronos.benchmark.portal.dto.run.StartCondition.Kind;
import com.kronos.benchmark.portal.dto.run.StartCondition.State;
import com.kronos.benchmark.portal.dto.run.StartCondition.Who;
import com.kronos.benchmark.portal.dto.run.StartReadiness;
import com.kronos.benchmark.portal.dto.run.StartRunRequest;
import com.kronos.benchmark.portal.dto.run.WorkerResponse;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.mapper.WorkloadMapper;
import com.kronos.benchmark.portal.model.access.AccessList;
import com.kronos.benchmark.portal.model.application.ApplicationRole;
import com.kronos.benchmark.portal.model.application.ReadyApplication;
import com.kronos.benchmark.portal.model.monitoring.EvidenceDecision;
import com.kronos.benchmark.portal.model.run.BatchMarker;
import com.kronos.benchmark.portal.model.run.RunOwnership;
import com.kronos.benchmark.portal.model.run.RunRecord;
import com.kronos.benchmark.portal.model.run.Visibility;
import com.kronos.benchmark.portal.repository.AccessRepository;
import com.kronos.benchmark.portal.repository.ParticipantDirectory;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.security.CurrentUser;
import com.kronos.benchmark.portal.security.RunAccess;
import com.kronos.benchmark.portal.security.RunRights;
import com.kronos.benchmark.portal.service.ApplicationService;
import com.kronos.benchmark.portal.service.StartChecks;
import com.kronos.benchmark.portal.service.monitoring.MonitoringService;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Asks the worker to start and stop benchmarks, and shows what it has written. The worker decides everything else.
 *
 * <p>A run belongs to the owner of its application. What a person may do with it comes from the person's role on that
 * application, see {@link RunAccess}. A run that a person may not read does not exist for them.
 */
@Service
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class RunService {

    private final RunRepository runs;
    private final ApplicationService applications;
    private final AccessRepository access;
    private final MonitoringService monitoring;
    private final RawEvidenceService rawEvidence;
    private final RunAccess rules;
    private final ParticipantDirectory participantDirectory;
    private final Clock clock;
    private final WorkloadMapper mapper;

    /** What this person may do with the run, see {@link RunAccess}. */
    private RunRights rights(RunRecord run, CurrentUser user) {
        RunSummary.State state = state(run);
        boolean unfinished = state == RunSummary.State.QUEUED || state == RunSummary.State.RUNNING
                || runs.isCleanupRequested(run.runId())
                || runs.openBatches().stream().anyMatch(batch -> batch.runId().equals(run.runId()));
        return rules.rights(run, unfinished, user);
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
                active.filter(runId -> follows(runId, user)).orElse(null),
                pending.stream().map(PendingCleanup::applicationId).distinct().toList(),
                runs.heartbeat().map(Heartbeat::updatedAt).orElse(null), pending,
                busy ? busyWith(active, user) : null);
    }

    /** The active run, or else the oldest waiting one, when the person may run its application or follow it. */
    private WorkerResponse.BusyWith busyWith(Optional<String> active, CurrentUser user) {
        Optional<RunRecord> run = active.flatMap(runs::find).or(() -> runs.findAll().stream()
                .filter(RunRecord::queued).reduce((newer, older) -> older));
        return run.filter(found -> rights(found, user).status() || applications.mayUse(found.applicationId(), user))
                .map(found -> {
                    RunStatus status = found.status();
                    boolean running = status != null && status.state() == RunState.RUNNING;
                    return new WorkerResponse.BusyWith(found.runId(), found.applicationId(), found.applicationName(),
                            found.preset(), found.requestedAt(), !running,
                            user.email().equals(found.ownership().startedBy()),
                            rights(found, user).manage() ? found.ownership().startedBy() : null,
                            running && status.stage() != null ? status.stage().name() : null,
                            running ? status.executionNumber() : 0, running ? status.executionCount() : 0);
                })
                .orElse(null);
    }

    public List<RunSummary> findAll(CurrentUser user) {
        Map<String, PendingCleanup> pending = pendingByRun();
        return runs.findAll().stream()
                .map(run -> Map.entry(run, rights(run, user)))
                .filter(entry -> entry.getValue().readable())
                .map(entry -> summary(entry.getKey(), pending, user, entry.getValue()))
                .toList();
    }

    /** Who may read only the published copy of the report gets its summary and nothing about its work. */
    public RunProgress find(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        RunRights rights = rights(run, user);
        if (!rights.status()) {
            return RunProgress.builder().run(summary(run, Map.of(), user, rights)).workerResponds(true).build();
        }
        RunStatus status = run.status();
        Map<String, PendingCleanup> pending = pendingByRun();
        RunSummary summary = summary(run, pending, user, rights);
        boolean active = summary.state() == RunSummary.State.QUEUED || summary.state() == RunSummary.State.RUNNING;
        Optional<Heartbeat> heartbeat = runs.heartbeat();
        boolean fresh = freshHeartbeat().isPresent();
        int number = status == null ? 0 : status.executionNumber();
        int current = loadSeconds(run.workloads(), number - 1);
        Instant loadEnd = status != null && status.stage() == RunStage.EXECUTE && current > 0
                ? status.updatedAt().plusSeconds(current) : null;
        return RunProgress.builder()
                .run(summary)
                .stage(status == null ? null : status.stage())
                .executionId(status == null ? null : status.executionId())
                .executionNumber(number)
                .executionCount(status == null ? 0 : status.executionCount())
                .updatedAt(status == null ? null : status.updatedAt())
                .workerResponds(!active || !run.queued() || fresh)
                .cancelRequested(runs.isCancelRequested(runId))
                .cancellable(active && run.queued() && rights.control())
                .detail(status == null ? null : status.detail())
                .liveness(liveness(summary.state(), run.queued(), fresh))
                .workerSeenAt(heartbeat.map(Heartbeat::updatedAt).orElse(null))
                .plannedLoadSeconds(current)
                .plannedLoadTotal(totalLoadSeconds(run.workloads()))
                .plannedLoadEndAt(loadEnd)
                .settlementSeconds(run.settlement())
                .pendingCleanup(rights.control() ? pending.get(runId) : null)
                .build();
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
        RunOptions options = mapper.toRunOptions(request.options());
        ReadyApplication ready = applications.requireReady(request.applicationId(), user);
        LoadedConfiguration application = ready.configuration();
        try {
            Workloads.of(request.preset(), options);
        } catch (InvalidOptionsException e) {
            throw PortalException.invalid("INVALID_OPTIONS", e.getMessage());
        }
        applications.requireOfficialPrice(request.preset(), application);
        refuseWhilePaused();
        requireWorker();
        refuseWhileBusy();
        List<PendingCleanup> inTheWay = allInTheWay(request.applicationId(), user);
        refuseDataOfOthers(inTheWay, user);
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
        // Last before anything is created: an official run without ready monitoring never exists (decision 108).
        EvidenceDecision evidence =
                monitoring.evidence(request.applicationId(), ready.owner(), request.preset(), user);
        Instant now = clock.instant();
        String runId = RunIds.create(now);
        // First, so that the run has its owner from its first moment on.
        runs.saveOwnership(runId, RunOwnership.of(ready.owner(), user.email(), now, evidence));
        // Only when it is needed, so that runs without it stay readable for the worker of the release before.
        runs.request(new RunRequest("1", runId, now, request.preset(), options, application.document(),
                request.cleanUpFirst(), evidence.required() ? new RunRequest.Evidence(true) : null));
        monitoring.runStarted(runId, request.applicationId(), ready.owner(), evidence);
        return find(runId, user);
    }

    /**
     * Everything that {@link #start} looks at, each with its own answer, so that a person sees all of it at once and
     * before the start. The start checks again and decides. Who may not start runs of the application learns only that:
     * the setup and what else is in the Google Cloud project are not for viewers (decision 106).
     */
    public StartReadiness readiness(String applicationId, String presetName, CurrentUser user) {
        Preset preset = preset(presetName);
        StartCondition role = applications.roleCondition(applicationId, user);
        if (role.state().blocks()) {
            return new StartReadiness(List.of(role), null);
        }
        List<StartCondition> conditions = new ArrayList<>(List.of(role));
        conditions.addAll(applications.startConditions(applicationId, preset, user));
        StartReadiness infrastructure = monitoring.startReadiness(applicationId, preset, user);
        conditions.addAll(infrastructure.conditions());
        List<PendingCleanup> inTheWay = allInTheWay(applicationId, user);
        StartCondition data = StartChecks.of(Kind.TEST_DATA, State.INVALID,
                StartChecks.manager(applications.ownerOf(applicationId, user), user),
                () -> refuseDataOfOthers(inTheWay, user));
        if (data.state().blocks()) {
            conditions.add(data);
        } else if (inTheWay.stream().anyMatch(pending -> pending.state() != CleanupState.LEFTOVER)) {
            conditions.add(new StartCondition(Kind.TEST_DATA, State.WARNING, List.of("Test data of an earlier run is "
                    + "still in the application. Kronos asks before it removes it"), null));
        }
        StartCondition limit =
                StartChecks.of(Kind.RUN_LIMIT, State.WAITING, Who.ADMINISTRATOR, () -> refuseOverLimit(user));
        if (limit.state().blocks()) {
            conditions.add(limit);
        }
        conditions.add(Stream.<StartCondition>of(
                        StartChecks.of(Kind.KRONOS, State.WAITING, null, this::refuseWhilePaused),
                        StartChecks.of(Kind.KRONOS, State.INVALID, StartChecks.administrator(user), this::requireWorker),
                        StartChecks.of(Kind.KRONOS, State.WAITING, null, this::refuseWhileBusy))
                .filter(condition -> condition.state().blocks()).findFirst()
                .orElseGet(() -> StartCondition.ready(Kind.KRONOS)));
        return new StartReadiness(conditions, infrastructure.accessCheck());
    }

    /**
     * Has the access to Google Cloud checked again when that is needed, and says what {@link #readiness} says afterwards.
     * Everybody who may start runs of the application may ask for it.
     */
    public StartReadiness checkAgain(String applicationId, String presetName, CurrentUser user) {
        applications.requireMayStart(applicationId, user);
        monitoring.checkForStart(applicationId, preset(presetName), user);
        return readiness(applicationId, presetName, user);
    }

    private static Preset preset(String name) {
        return Arrays.stream(Preset.values()).filter(one -> one.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> PortalException.invalid("INVALID_OPTIONS", "There is no benchmark with this name"));
    }

    private void requireWorker() {
        if (freshHeartbeat().isEmpty()) {
            throw PortalException.conflict("NO_WORKER", "No worker is running. Start it with: docker compose up -d runner");
        }
    }

    private void refuseWhileBusy() {
        if (runs.hasRequests()) {
            throw PortalException.conflict("BUSY", "Another benchmark is waiting or running. Only one can run at a time");
        }
    }

    private void refuseDataOfOthers(List<PendingCleanup> inTheWay, CurrentUser user) {
        if (!inTheWay.stream().allMatch(pending -> manages(pending, user))) {
            throw PortalException.conflict("KEPT_BY_SOMEBODY_ELSE", "Test data of somebody else's benchmark is still at "
                    + "this address, so no benchmark can start. It can be cleaned up by the person who started that "
                    + "benchmark, by the owner of the application, or by a Kronos administrator");
        }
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
        controlled(runId, user);
        RunProgress progress = find(runId, user);
        if (progress.pendingCleanup() == null) {
            throw PortalException.conflict("NOTHING_TO_CLEAN",
                    "This run has no test data left, or it is still running");
        }
        refuseWhilePaused();
        requireWorker();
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

    /** Who may use the application besides its owner. Only for those who manage it. */
    public ApplicationAccess access(String id, CurrentUser user) {
        return applications.access(id, participants(), user);
    }

    /** Under the lock of {@link #start}, so that a start never interleaves with a change of access. */
    public synchronized ApplicationAccess grantAccess(
            String id, List<String> emails, ApplicationRole role, CurrentUser user) {
        return applications.grant(id, emails.stream().map(RunService::normalized).toList(), role, participants(), user);
    }

    /**
     * Under the lock of {@link #start}: once the answer is there, this person cannot start a new run or read a report of
     * the application. Runs that the person started go on, and stay theirs to follow, stop and clean up.
     */
    public synchronized ApplicationAccess revokeAccess(String id, String email, CurrentUser user) {
        return applications.revoke(id, normalized(email), participants(), user);
    }

    public synchronized ApplicationAccess shareWithEveryone(String id, ApplicationRole role, CurrentUser user) {
        return applications.shareWithEveryone(id, role, participants(), user);
    }

    public synchronized ApplicationAccess unshareWithEveryone(String id, CurrentUser user) {
        return applications.unshareWithEveryone(id, participants(), user);
    }

    /**
     * Who may get a role: the participants as the monitor last read them, without anybody else; until the switch to the
     * IAP policy, those that {@code access.json} lists (decision 107).
     */
    private Set<String> participants() {
        AccessList current = access.load();
        if (current.listsParticipants()) {
            return current.participants();
        }
        return participantDirectory.snapshot().map(snapshot -> Set.copyOf(snapshot.participants())).orElse(Set.of());
    }

    private static String normalized(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Takes effect at once, also for a page that somebody else has open. Only the owner of the application and
     * administrators decide it, not somebody who was only allowed to run the application.
     */
    public synchronized RunProgress setVisibility(String runId, Visibility visibility, CurrentUser user) {
        RunRecord run = readable(runId, user);
        if (!rights(run, user).manage()) {
            throw PortalException.forbidden("Only the owner of the application or an administrator can share this report");
        }
        runs.saveOwnership(runId, run.ownership().withVisibility(visibility));
        applications.record(user, "REPORT_" + visibility.name(), run.applicationId(), runId, null);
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
        applications.record(user, "REPORT_DELETED", run.applicationId(), runId, null);
        monitoring.runDeleted(runId);
    }

    public RunProgress cancel(String runId, CurrentUser user) {
        controlled(runId, user);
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

    /**
     * The file of the worker for everybody with a role on the application, and the published part for everybody else.
     * Who started the run but has no role any more reads neither.
     */
    public Resource result(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        RunRights rights = rights(run, user);
        if (!rights.report() && !rights.sharedCopy()) {
            throw noReport();
        }
        Path file = resultFile(runId);
        return rights.report() ? new FileSystemResource(file) : new ByteArrayResource(SharedResult.of(file));
    }

    private static PortalException noReport() {
        return PortalException.forbidden("Your access to this application has ended. You can still follow, stop and "
                + "clean up the runs you started, but not read their reports");
    }

    private Path resultFile(String runId) {
        return runs.result(runId).orElseThrow(() -> PortalException.notFound("A result of this run"));
    }

    /**
     * Evidence is offered only after the end, because the worker still writes before. It is never shared, and it holds
     * the setup of the application, so somebody who only started the run reads its report but not this.
     */
    public Path evidence(String runId, CurrentUser user) {
        requireEvidence(runId, user);
        rawEvidence.bringBack(runId);
        // That can take minutes, and the report may be deleted by now.
        requireEvidence(runId, user);
        return runs.folder(runId);
    }

    private void requireEvidence(String runId, CurrentUser user) {
        if (!rights(readable(runId, user), user).manage()) {
            throw PortalException.forbidden("The evidence contains the setup of the application. Only its owner or an "
                    + "administrator can download it");
        }
        resultFile(runId);
    }

    /**
     * What the infrastructure did during the run. With resource names for everybody with a role on the application,
     * without them in the published copy.
     */
    public InfrastructureResponse infrastructure(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        RunRights rights = rights(run, user);
        if (!rights.report() && !rights.sharedCopy()) {
            throw noReport();
        }
        return monitoring.infrastructure(run, rights.report(), rights.manage());
    }

    /** Collects the measurements once more, for the owner and administrators. The benchmark is not repeated. */
    public InfrastructureResponse collectInfrastructure(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        RunRights rights = rights(run, user);
        if (!rights.manage()) {
            throw PortalException.forbidden("Only the owner of the application or an administrator can collect the "
                    + "measurements again");
        }
        return monitoring.collectAgain(run, rights.report(), rights.manage());
    }

    /** The response cases the run was started with, to judge its findings against. Part of the full report. */
    public RunCases cases(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        if (!rights(run, user).report()) {
            throw rights(run, user).status() ? noReport()
                    : PortalException.forbidden("This report was shared with you for reading only");
        }
        return applications.cases(run);
    }

    private RunRecord readable(String runId, CurrentUser user) {
        return runs.find(runId).filter(run -> rights(run, user).readable())
                .orElseThrow(() -> PortalException.notFound("This run"));
    }

    /** A run that this person may stop and clean up. */
    private RunRecord controlled(String runId, CurrentUser user) {
        RunRecord run = readable(runId, user);
        if (!rights(run, user).control()) {
            throw PortalException.forbidden("Only the owner of the application, an administrator, or who started this "
                    + "run can stop it or clean it up");
        }
        return run;
    }

    /** Whether the person may learn the ID and progress of this run. */
    private boolean follows(String runId, CurrentUser user) {
        return user.admin() || runs.find(runId).filter(run -> rights(run, user).status()).isPresent();
    }

    /** Whether the person may clean up the test data of this run. */
    private boolean manages(PendingCleanup pending, CurrentUser user) {
        return user.admin() || runs.find(pending.runId()).filter(run -> rights(run, user).control()).isPresent();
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

    private static RunSummary summary(
            RunRecord run, Map<String, PendingCleanup> pending, CurrentUser user, RunRights rights) {
        boolean managed = rights.status();
        boolean starter = user.email().equals(run.ownership().startedBy());
        RunStatus status = run.status();
        RunSummary.State state = state(run);
        PresetCategory category = run.preset() == null ? null : run.preset().category();
        CleanupState cleanup = !managed || state != RunSummary.State.FINISHED ? null
                : pending.containsKey(run.runId()) ? pending.get(run.runId()).state() : CleanupState.CLEAN;
        return RunSummary.builder()
                .runId(run.runId())
                .applicationId(run.applicationId())
                .applicationName(run.applicationName())
                .baseUrl(managed ? run.baseUrl() : null)
                .preset(run.preset())
                .category(category)
                .requestedAt(run.requestedAt())
                .state(state)
                .verdict(status == null ? null : status.verdict())
                .official(category == PresetCategory.OFFICIAL)
                .size(size(run.workloads()))
                .shape(shape(run))
                .cleanup(cleanup)
                .owner(run.ownership().owner())
                .visibility(run.ownership().visibility())
                .managed(managed)
                .startedBy(rights.manage() || starter ? run.ownership().startedBy() : null)
                .mayShare(rights.manage())
                .mayControl(rights.control())
                .report(rights.report())
                .build();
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

    /** A custom benchmark is either a race or a sustained load, in every execution. Null before the worker has planned it. */
    private static WorkloadType shape(RunRecord run) {
        if (run.preset() != Preset.CUSTOM || run.workloads() == null) {
            return null;
        }
        String type = run.workloads().path(0).path("type").asString();
        return Stream.of(WorkloadType.values()).filter(shape -> shape.name().equals(type)).findFirst().orElse(null);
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

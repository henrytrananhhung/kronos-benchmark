package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest.TargetState;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.dto.response.InfrastructureResponse;
import com.kronos.benchmark.portal.dto.response.InfrastructureResponse.Execution;
import com.kronos.benchmark.portal.dto.response.InfrastructureResponse.Resource;
import com.kronos.benchmark.portal.dto.response.InfrastructureResponse.Status;
import com.kronos.benchmark.portal.dto.response.MonitoringResponse;
import com.kronos.benchmark.portal.dto.response.MonitoringStatus;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.ProjectApproval;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.repository.MonitoringRepository;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.security.CurrentUser;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Optional measurements of Google Cloud: what an application names, whether an administrator has approved its project, and
 * what the monitor is asked for. The portal never talks to Google. A problem here never stops a benchmark, a report or a
 * cleanup, and nothing here changes a verdict.
 */
@Service
public class MonitoringService {

    private static final Logger LOG = LoggerFactory.getLogger(MonitoringService.class);
    private static final String VERSION = "1";
    private static final String METRICS_ROLE = "roles/monitoring.viewer";
    /** The monitor gives a sign of life with every step, and one step can wait for slow answers. */
    private static final Duration SILENT = Duration.ofMinutes(5);

    private final AdminService admin;
    private final MonitoringRepository monitoring;
    private final ApplicationService applications;
    private final RunRepository runs;
    private final Clock clock;
    private final PortalProperties.Monitoring settings;

    MonitoringService(MonitoringRepository monitoring, ApplicationService applications, RunRepository runs, Clock clock,
            PortalProperties properties, AdminService admin) {
        this.admin = admin;
        this.monitoring = monitoring;
        this.applications = applications;
        this.runs = runs;
        this.clock = clock;
        this.settings = properties.monitoring();
    }

    public MonitoringResponse find(String id, CurrentUser user) {
        String owner = managedOwner(id, user);
        Optional<MonitoringTarget> target = monitoring.settings(id);
        String projectId = target.map(MonitoringTarget::projectId).orElse(null);
        Optional<ProjectApproval> approval = target.flatMap(found -> monitoring.approval(owner, projectId));
        Optional<AccessCheckRequest> check = monitoring.check(id);
        Map<ResourceType, Integer> limits = new EnumMap<>(ResourceType.class);
        Arrays.stream(ResourceType.values()).filter(type -> type.limit() > 0)
                .forEach(type -> limits.put(type, type.limit()));
        return new MonitoringResponse(applications.monitoringStatus(id, owner), projectId,
                target.map(MonitoringTarget::resources).orElse(List.of()),
                approval.map(ProjectApproval::approvedBy).orElse(null),
                approval.map(ProjectApproval::approvedAt).orElse(null), limits,
                commands(target, "add-iam-policy-binding"), commands(target, "remove-iam-policy-binding"),
                isMonitorRunning(), check.filter(asked -> monitoring.checkResult(id, asked).isEmpty()).isPresent(),
                check.flatMap(asked -> monitoring.checkResult(id, asked)).orElse(null));
    }

    /** One line for each predefined role of Google that only reads. */
    private List<String> commands(Optional<MonitoringTarget> target, String action) {
        return target.map(found -> Stream.concat(Stream.of(METRICS_ROLE),
                        found.resources().stream().map(resource -> resource.type().viewerRole())).distinct()
                .map(role -> "gcloud projects " + action + " " + found.projectId() + " --member=serviceAccount:"
                        + settings.serviceAccount() + " --role=" + role + " --condition=None").toList())
                .orElse(List.of());
    }

    /** Another project needs its own approval; other resources in an approved project do not. */
    public synchronized MonitoringResponse save(String id, MonitoringTarget target, CurrentUser user) {
        managedOwner(id, user);
        if (!target.problems().isEmpty()) {
            throw PortalException.invalid("INVALID_MONITORING", String.join(". ", target.problems()));
        }
        monitoring.saveSettings(id, target);
        monitoring.deleteCheck(id);
        return find(id, user);
    }

    /** Nothing of this application is read any more, also not for a run that still waits. Collected data stays. */
    public synchronized MonitoringResponse turnOff(String id, CurrentUser user) {
        managedOwner(id, user);
        remove(id);
        return find(id, user);
    }

    /** The application is gone; its reports and what was collected for them stay. */
    synchronized void applicationDeleted(String id) {
        remove(id);
    }

    private void remove(String id) {
        monitoring.deleteSettings(id);
        monitoring.deleteCheck(id);
        stopPending(run -> id.equals(run.applicationId()), request -> true, TargetState.NOT_SET_UP);
    }

    public synchronized MonitoringResponse approve(String id, String projectId, CurrentUser user) {
        String owner = managedOwner(id, user);
        requireAdmin(user);
        admin.requireFreshParticipants();
        if (monitoring.settings(id).filter(target -> target.projectId().equals(projectId)).isEmpty()) {
            throw PortalException.conflict("PROJECT_CHANGED",
                    "The project of this application was changed in the meantime. Look at the new project first");
        }
        monitoring.saveApproval(new ProjectApproval(owner, projectId, user.email(), clock.instant()));
        LOG.info("{} approves the project of {} for monitoring", user.email(), id);
        return find(id, user);
    }

    /** Takes effect at once, also for collections that have begun. What is in finished reports stays there. */
    public synchronized MonitoringResponse withdraw(String id, CurrentUser user) {
        String owner = managedOwner(id, user);
        requireAdmin(user);
        monitoring.settings(id).ifPresent(target -> {
            monitoring.deleteApproval(owner, target.projectId());
            monitoring.deleteCheck(id);
            stopPending(run -> Objects.equals(run.ownership().owner(), owner),
                    request -> request.target().projectId().equals(target.projectId()), TargetState.WITHDRAWN);
        });
        return find(id, user);
    }

    private static void requireAdmin(CurrentUser user) {
        if (!user.admin()) {
            throw PortalException.forbidden("Only an administrator can approve projects");
        }
    }

    /** The new token makes the monitor drop what it has read so far. The computer of Kronos is still measured. */
    private void stopPending(Predicate<RunRecord> ofRun, Predicate<MonitoringRequest> ofRequest, TargetState state) {
        monitoring.requests().stream()
                .filter(request -> request.targetState() == TargetState.INCLUDED && ofRequest.test(request))
                .filter(request -> !isFinished(request))
                .filter(request -> runs.find(request.runId()).filter(ofRun).isPresent())
                .forEach(request -> monitoring.saveRequest(request.with(newToken(), state, request.target())));
    }

    private boolean isFinished(MonitoringRequest request) {
        return monitoring.result(request).filter(MonitoringResult::finished).isPresent();
    }

    /** Asks the monitor whether Google lets it read the named resources. It answers within seconds. */
    public synchronized MonitoringResponse check(String id, CurrentUser user) {
        managedOwner(id, user);
        MonitoringResponse now = find(id, user);
        if (now.status() != MonitoringStatus.APPROVED) {
            throw PortalException.conflict("PROJECT_NOT_APPROVED",
                    "An administrator has to approve the project before Kronos reads anything there");
        }
        if (!now.monitorRunning()) {
            throw PortalException.conflict("NO_MONITOR", "The monitor of Kronos is not running. Ask an administrator");
        }
        if (!now.checking()) {
            monitoring.saveCheck(id,
                    new AccessCheckRequest(newToken(), new MonitoringTarget(now.projectId(), now.resources())));
        }
        return find(id, user);
    }

    private String managedOwner(String id, CurrentUser user) {
        String owner = applications.managedOwner(id, user);
        if (!settings.enabled()) {
            throw PortalException.notFound("Infrastructure monitoring");
        }
        return owner;
    }

    /**
     * Remembers what this run should be measured with. Called with every start, also without settings, because the
     * computer of Kronos is measured for every run.
     */
    synchronized void runStarted(String runId, String applicationId, String owner) {
        if (!settings.enabled()) {
            return;
        }
        try {
            Optional<MonitoringTarget> target = monitoring.settings(applicationId);
            monitoring.saveRequest(new MonitoringRequest(VERSION, runId, newToken(),
                    target.isEmpty() ? TargetState.NOT_SET_UP
                            : isApproved(owner, target.get()) ? TargetState.INCLUDED : TargetState.NOT_APPROVED,
                    target.orElse(null), null));
        } catch (RuntimeException e) {
            LOG.error("{}: no measurements are asked for ({})", runId, e.getClass().getName());
        }
    }

    private boolean isApproved(String owner, MonitoringTarget target) {
        return monitoring.approval(owner, target.projectId()).isPresent();
    }

    /** Tells the monitor the load times of runs that have ended. It has no access to the runs themselves. */
    @Scheduled(fixedDelay = 15_000)
    public synchronized void completeRequests() {
        if (!settings.enabled()) {
            return;
        }
        for (MonitoringRequest request : monitoring.requests()) {
            if (request.executions() != null) {
                continue;
            }
            try {
                Optional<RunRecord> run = runs.find(request.runId());
                if (run.isEmpty()) {
                    monitoring.deleteRun(request.runId());
                } else if (hasEnded(run.get())) {
                    monitoring.saveRequest(request.with(windows(request.runId())));
                }
            } catch (KronosException e) {
                LOG.warn("{}: {}", request.runId(), e.getMessage());
            }
        }
    }

    /** Completes deletions that were interrupted, for example because the portal was stopped. */
    @EventListener(ApplicationReadyEvent.class)
    public synchronized void finishDeletions() {
        monitoring.requests().stream().map(MonitoringRequest::runId).filter(runId -> runs.find(runId).isEmpty())
                .forEach(monitoring::deleteRun);
    }

    /** After the run itself is marked as deleted: from then on nothing here writes a request for it any more. */
    synchronized void runDeleted(String runId) {
        monitoring.deleteRun(runId);
    }

    private static boolean hasEnded(RunRecord run) {
        return !run.queued() && run.status() != null && run.status().state() != RunStatus.State.RUNNING;
    }

    /** The load times that the worker has recorded. Empty for older results and for a run that never sent anything. */
    private List<LoadWindow> windows(String runId) {
        return executions(runId).stream().filter(execution -> execution.timing() != null)
                .map(execution -> new LoadWindow(execution.id(), execution.timing())).toList();
    }

    private List<Execution> executions(String runId) {
        List<Execution> executions = new ArrayList<>();
        runs.result(runId).map(file -> JsonFiles.read(file, JsonNode.class)).ifPresent(result ->
                result.path("executions").forEach(execution -> {
                    JsonNode timing = execution.path("timing");
                    String id = execution.at("/workload/id").asString();
                    executions.add(InfrastructureReport.execution(id, timing.isObject()
                            ? JsonMappers.standard().treeToValue(timing, LoadTiming.class) : null,
                            runs.generatorSamples(runId, id)));
                }));
        return executions;
    }

    /**
     * What this person may see. The caller has checked that the person may read the report at all.
     *
     * @param withNames whether the person may see the names of the resources: everybody with a role on the application
     * @param mine      whether the person may collect the measurements again: the owner and administrators
     */
    public InfrastructureResponse infrastructure(RunRecord run, boolean withNames, boolean mine) {
        Optional<MonitoringRequest> request = monitoring.request(run.runId());
        Optional<MonitoringResult> result = request.flatMap(monitoring::result);
        List<Resource> resources = result.map(found ->
                InfrastructureReport.resources(request.get(), found, withNames)).orElse(List.of());
        Status status = InfrastructureReport.status(settings.enabled(), request, resources);
        return new InfrastructureResponse(status,
                settings.enabled() && request.isPresent() && result.filter(MonitoringResult::finished).isEmpty(),
                result.map(MonitoringResult::nextAttemptAt).orElse(null), isMonitorRunning(),
                mine && again(run).request() != null, resources,
                result.map(found -> InfrastructureReport.kronos(request.get(), found)).orElse(null),
                hasEnded(run) ? executions(run.runId()) : List.of());
    }

    /** Everything that the monitor has collected, with all names: only for whoever may download the evidence. */
    public Optional<Path> resultFile(String runId) {
        return monitoring.resultFile(runId);
    }

    private boolean isMonitorRunning() {
        return monitoring.heartbeat().map(Heartbeat::updatedAt)
                .filter(last -> last.plus(SILENT).isAfter(clock.instant())).isPresent();
    }

    /** Asks for the measurements of a finished run once more. The benchmark is not repeated. */
    public synchronized InfrastructureResponse collectAgain(RunRecord run, boolean withNames, boolean mine) {
        Again again = again(run);
        if (again.request() == null) {
            throw PortalException.conflict(again.code(), again.refusal());
        }
        // Read again under the lock: a deletion marks the run before it asks for this lock.
        if (runs.find(run.runId()).isEmpty()) {
            throw PortalException.notFound("This run");
        }
        monitoring.saveRequest(again.request());
        return infrastructure(run, withNames, mine);
    }

    /** Either a new request, or why there is none. */
    private record Again(MonitoringRequest request, String code, String refusal) {

        static Again refused(String code, String refusal) {
            return new Again(null, code, refusal);
        }
    }

    private Again again(RunRecord run) {
        if (!settings.enabled()) {
            return Again.refused("MONITORING_OFF", "This Kronos has no infrastructure monitoring");
        }
        if (!hasEnded(run)) {
            return Again.refused("RUN_ACTIVE", "The measurements are collected after the end of the run");
        }
        Optional<MonitoringRequest> last = monitoring.request(run.runId());
        if (last.filter(request -> !isFinished(request)).isPresent()) {
            return Again.refused("ALREADY_COLLECTING", "The measurements of this run are being collected already");
        }
        List<LoadWindow> windows = windows(run.runId());
        if (windows.isEmpty()) {
            return Again.refused("NO_LOAD_TIMES", "This run has no recorded load times, so its measurements cannot be found");
        }
        Optional<MonitoringTarget> today = run.applicationId() == null ? Optional.empty()
                : monitoring.settings(run.applicationId());
        Optional<MonitoringTarget> target = last.map(MonitoringRequest::target).filter(then -> !hadWrongName(last.get()))
                .or(() -> today);
        if (target.isEmpty()) {
            return new Again(new MonitoringRequest(
                    VERSION, run.runId(), newToken(), TargetState.NOT_SET_UP, null, windows), null, null);
        }
        if (today.isEmpty()) {
            return Again.refused("MONITORING_NOT_SET_UP", "Infrastructure monitoring is turned off for this application");
        }
        if (!isApproved(run.ownership().owner(), target.get())) {
            return Again.refused("PROJECT_NOT_APPROVED",
                    "An administrator has to approve the project before Kronos reads anything there");
        }
        return new Again(new MonitoringRequest(
                VERSION, run.runId(), newToken(), TargetState.INCLUDED, target.get(), windows), null, null);
    }

    /** Then the settings of today are better than those at the start: their mistake was probably corrected. */
    private boolean hadWrongName(MonitoringRequest request) {
        return monitoring.result(request).stream().flatMap(result -> result.resources().stream())
                .anyMatch(resource -> resource.configurationProblem() == MissingReason.NOT_FOUND);
    }

    private static String newToken() {
        return UUID.randomUUID().toString();
    }
}

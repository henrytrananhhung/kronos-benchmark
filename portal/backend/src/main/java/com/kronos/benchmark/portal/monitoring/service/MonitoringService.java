package com.kronos.benchmark.portal.monitoring.service;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest.TargetState;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.access.service.AdminService;
import com.kronos.benchmark.portal.application.service.ApplicationService;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.exception.PortalException;
import com.kronos.benchmark.portal.common.model.AuditEntry;
import com.kronos.benchmark.portal.common.repository.AuditRepository;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import com.kronos.benchmark.portal.monitoring.dto.HostingRequest;
import com.kronos.benchmark.portal.monitoring.dto.InfrastructureResponse;
import com.kronos.benchmark.portal.monitoring.dto.InfrastructureResponse.Execution;
import com.kronos.benchmark.portal.monitoring.dto.InfrastructureResponse.Resource;
import com.kronos.benchmark.portal.monitoring.dto.InfrastructureResponse.Status;
import com.kronos.benchmark.portal.monitoring.dto.MonitoringResponse;
import com.kronos.benchmark.portal.monitoring.dto.MonitoringStatus;
import com.kronos.benchmark.portal.monitoring.dto.OfficialStatus;
import com.kronos.benchmark.portal.monitoring.model.EvidenceDecision;
import com.kronos.benchmark.portal.monitoring.model.Hosting;
import com.kronos.benchmark.portal.monitoring.model.ProjectApproval;
import com.kronos.benchmark.portal.monitoring.repository.MonitoringRepository;
import com.kronos.benchmark.portal.run.model.RunRecord;
import com.kronos.benchmark.portal.run.repository.RunRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Measurements of Google Cloud: what an application names, whether an administrator has approved its project, and what the
 * monitor is asked for. The portal never talks to Google. Nothing here changes a verdict. On a Kronos with monitoring, an
 * official run of an application on Google Cloud starts only when its monitoring is ready, and its official record says
 * whether its evidence is complete (decision 108); every other benchmark, report and cleanup works without it.
 */
@Service
@Slf4j
public class MonitoringService {

    private static final String VERSION = "1";
    private static final String METRICS_ROLE = "roles/monitoring.viewer";
    /** The monitor gives a sign of life with every step, and one step can wait for slow answers. */
    private static final Duration SILENT = Duration.ofMinutes(5);
    /** An access check says something about the settings it checked, for this long. */
    static final Duration CHECK_VALID = Duration.ofMinutes(60);
    private static final String PLACEHOLDER_PROJECT = "placeholder-project";

    private final AdminService admin;
    private final MonitoringRepository monitoring;
    private final ApplicationService applications;
    private final RunRepository runs;
    private final Clock clock;
    private final PortalProperties.Monitoring settings;
    private final AuditRepository audit;

    MonitoringService(MonitoringRepository monitoring, ApplicationService applications, RunRepository runs, Clock clock,
            PortalProperties properties, AdminService admin, AuditRepository audit) {
        this.audit = audit;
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
        Optional<AccessCheckResult> answer = check.flatMap(asked -> monitoring.checkResult(id, asked));
        Optional<Hosting> hosting = monitoring.hosting(id);
        Optional<Hosting.Confirmation> confirmation = hosting.map(Hosting::confirmation);
        Optional<Hosting.Approval> outside = hosting.map(Hosting::outsideApproval);
        return MonitoringResponse.builder()
                .status(applications.monitoringStatus(id, owner))
                .projectId(projectId)
                .resources(target.map(MonitoringTarget::resources).orElse(List.of()))
                .approvedBy(approval.map(ProjectApproval::approvedBy).orElse(null))
                .approvedAt(approval.map(ProjectApproval::approvedAt).orElse(null))
                .limits(limits)
                .grantCommands(commands(target, "add-iam-policy-binding"))
                .revokeCommands(commands(target, "remove-iam-policy-binding"))
                .monitorRunning(isMonitorRunning())
                .checking(check.filter(asked -> monitoring.checkResult(id, asked).isEmpty()).isPresent())
                .check(answer.orElse(null))
                .where(hosting.map(Hosting::where).orElse(null))
                .platform(hosting.map(Hosting::platform).orElse(null))
                .notPart(hosting.map(Hosting::notPart).orElse(List.of()))
                .confirmedBy(confirmation.map(Hosting.Confirmation::by).orElse(null))
                .confirmedAt(confirmation.map(Hosting.Confirmation::at).orElse(null))
                .confirmed(target.isPresent() && hosting.filter(found -> found.confirms(target.get())).isPresent())
                .notUsed(confirmation.map(Hosting.Confirmation::notUsed).orElse(List.of()))
                .outsideApprovedBy(outside.map(Hosting.Approval::by).orElse(null))
                .outsideApprovedAt(outside.map(Hosting.Approval::at).orElse(null))
                .apiDisabled(apiDisabled(answer))
                .unnamed(unnamed(target, hosting, answer))
                .officialProblems(officialProblems(owner, target, hosting, answer))
                .build();
    }

    /** Kinds that the last check could not list because Google says that their API is disabled in the project. */
    private static List<ResourceType> apiDisabled(Optional<AccessCheckResult> answer) {
        return answer.map(AccessCheckResult::discovery).map(discovery -> discovery.unlisted().entrySet().stream()
                .filter(entry -> entry.getValue() == MissingReason.API_DISABLED).map(Map.Entry::getKey).sorted()
                .toList()).orElse(List.of());
    }

    /** Resources that Google lists in the project, and that are neither named nor marked as not part of it. */
    private static List<MonitoredResource> unnamed(Optional<MonitoringTarget> target, Optional<Hosting> hosting,
            Optional<AccessCheckResult> answer) {
        if (target.isEmpty() || answer.isEmpty() || answer.get().discovery() == null) {
            return List.of();
        }
        Set<MonitoredResource> known = new HashSet<>(target.get().resources());
        hosting.ifPresent(found -> known.addAll(found.notPart()));
        return answer.get().discovery().found().stream().filter(resource -> !known.contains(resource)).toList();
    }

    /**
     * Why an official run of this application cannot start now, in sentences for whoever manages it. Empty when it can
     * (decision 108). The same list decides at the start.
     */
    private List<String> officialProblems(String owner, Optional<MonitoringTarget> target, Optional<Hosting> hosting,
            Optional<AccessCheckResult> answer) {
        List<String> problems = new ArrayList<>();
        if (hosting.isEmpty()) {
            problems.add("Say where the application runs");
            return problems;
        }
        switch (hosting.get().where()) {
            case GOOGLE_CLOUD_UNSUPPORTED -> problems.add("Official monitoring is not supported for "
                    + (hosting.get().platform() == null || hosting.get().platform().isBlank() ? "this platform"
                            : hosting.get().platform()) + " yet. Trial and custom benchmarks are possible");
            case OUTSIDE_GOOGLE_CLOUD -> {
                if (hosting.get().outsideApproval() == null) {
                    problems.add("An administrator has to confirm that the application runs outside Google Cloud");
                }
            }
            case GOOGLE_CLOUD -> googleCloudProblems(owner, target, hosting.get(), answer, problems);
        }
        return problems;
    }

    private void googleCloudProblems(String owner, Optional<MonitoringTarget> target, Hosting hosting,
            Optional<AccessCheckResult> answer, List<String> problems) {
        if (target.isEmpty()) {
            problems.add("Name the application's resources in Google Cloud");
            return;
        }
        if (target.get().resources().stream().noneMatch(resource -> resource.type() == ResourceType.CLOUD_RUN)) {
            problems.add("Name at least one Cloud Run service: the compute that serves the application");
        }
        if (!isApproved(owner, target.get())) {
            problems.add("An administrator has to approve the project");
        }
        if (answer.isEmpty()) {
            problems.add("Check the access");
        } else if (answer.get().checkedAt().plus(CHECK_VALID).isBefore(clock.instant())) {
            problems.add("The last access check is older than " + CHECK_VALID.toMinutes() + " minutes. Check the "
                    + "access again");
        } else if (!answer.get().readable()) {
            problems.add("Kronos cannot read every named resource. Fix the access, then check again");
            answer.get().resources().stream().filter(entry -> !entry.readable())
                    .filter(entry -> entry.configuration() == MissingReason.API_DISABLED
                            || entry.metrics() == MissingReason.API_DISABLED)
                    .forEach(entry -> problems.add(entry.resource().type().label() + " " + entry.resource().name()
                            + " is named, but Google says that the API for it is disabled. Enable the API, then "
                            + "check again"));
        } else if (answer.get().discovery() == null) {
            problems.add("Check the access again: the last check is from an older Kronos");
        } else {
            discoveryProblems(target.get(), hosting, answer.get(), problems);
        }
        if (!hosting.confirms(target.get())) {
            problems.add("Confirm that the named resources serve all of the application's requests");
        }
        if (!isMonitorRunning()) {
            problems.add("The monitor of Kronos is not running. Ask an administrator");
        }
    }

    /** Everything that serves the application has to be named: what Google lists, and what the services connect to. */
    private static void discoveryProblems(MonitoringTarget target, Hosting hosting, AccessCheckResult answer,
            List<String> problems) {
        AccessCheckResult.Discovery discovery = answer.discovery();
        new TreeMap<>(discovery.unlisted()).forEach((type, reason) -> {
            if (reason != MissingReason.API_DISABLED) {
                problems.add("Kronos could not list the resources of kind " + type.label() + " in the project ("
                        + reason + "). Give it read access, then check again");
            } else {
                apiDisabledProblem(target, hosting, discovery, type).ifPresent(problems::add);
            }
        });
        for (AccessCheckResult.Link link : discovery.linked()) {
            if (!link.projectId().equals(target.projectId())) {
                problems.add("Cloud Run service " + link.service() + " connects to Cloud SQL instance "
                        + link.instance() + " in another project. Kronos reads one project per application, so "
                        + "official benchmarks of it are not possible yet");
            } else if (!target.resources().contains(
                    new MonitoredResource(ResourceType.CLOUD_SQL, link.instance(), null))) {
                problems.add("Cloud Run service " + link.service() + " connects to Cloud SQL instance "
                        + link.instance() + ", which is not named");
            }
        }
        unnamed(Optional.of(target), Optional.of(hosting), Optional.of(answer)).forEach(resource -> problems.add(
                resource.type().label() + " " + resource.name()
                        + (resource.region() == null ? "" : " (" + resource.region() + ")")
                        + " is in the project, but neither named nor marked as not part of this application"));
    }

    /**
     * A kind whose API Google says is disabled in the project: Kronos could not look, which is not the same as having
     * found nothing. Nothing named or connected may need it, and the owner has to say that the application uses none.
     */
    private static Optional<String> apiDisabledProblem(MonitoringTarget target, Hosting hosting,
            AccessCheckResult.Discovery discovery, ResourceType type) {
        if (target.resources().stream().anyMatch(resource -> resource.type() == type)) {
            return Optional.of("A resource of kind " + type.label() + " is named, but Google says that its API is "
                    + "disabled in the project. Enable the API, then check again");
        }
        if (type == ResourceType.CLOUD_SQL) {
            Optional<AccessCheckResult.Link> needed = discovery.linked().stream()
                    .filter(link -> link.projectId().equals(target.projectId())).findFirst();
            if (needed.isPresent()) {
                return Optional.of("Cloud Run service " + needed.get().service() + " connects to Cloud SQL instance "
                        + needed.get().instance() + ", but Google says that the Cloud SQL Admin API is disabled in the "
                        + "project, so Kronos cannot read it. Enable the API, then check again");
            }
        }
        if (!hosting.confirmsNotUsed(target, type)) {
            return Optional.of("Kronos could not look for resources of kind " + type.label() + ": Google says that "
                    + "their API is disabled in the project. Confirm that the application uses none, or enable the API "
                    + "and check again");
        }
        return Optional.empty();
    }

    /**
     * Where the application runs. A change of the place takes back the confirmation and an administrator's approval for
     * outside Google Cloud.
     */
    public synchronized MonitoringResponse saveHosting(String id, HostingRequest request, CurrentUser user) {
        managedOwner(id, user);
        List<MonitoredResource> notPart = request.notPart() == null ? List.of() : request.notPart();
        for (MonitoredResource resource : notPart) {
            List<String> problems = new MonitoringTarget(PLACEHOLDER_PROJECT, List.of(resource)).problems();
            if (!problems.isEmpty() || resource.type() == ResourceType.KRONOS_VM) {
                throw PortalException.invalid("INVALID_HOSTING", problems.isEmpty() ? "This kind cannot be chosen"
                        : String.join(". ", problems));
            }
        }
        if (new HashSet<>(notPart).size() < notPart.size()) {
            throw PortalException.invalid("INVALID_HOSTING", "The same resource is marked twice");
        }
        if (monitoring.settings(id).filter(target -> target.resources().stream().anyMatch(notPart::contains))
                .isPresent()) {
            throw PortalException.invalid("INVALID_HOSTING",
                    "A resource cannot be named and marked as not part of the application at the same time");
        }
        String platform = request.where() == Hosting.Where.GOOGLE_CLOUD_UNSUPPORTED && request.platform() != null
                ? request.platform().strip() : null;
        Optional<Hosting> before = monitoring.hosting(id);
        boolean same = before.filter(found -> found.where() == request.where()).isPresent();
        monitoring.saveHosting(id, new Hosting(request.where(), platform, notPart,
                same ? before.get().confirmation() : null, same ? before.get().outsideApproval() : null));
        if (!same) {
            record(user, "HOSTING_CHANGED", id, request.where().name());
        }
        return find(id, user);
    }

    /**
     * That the named resources serve all of the application's requests. Counts only for the settings of now.
     *
     * @param notUsed kinds that the application does not use, said explicitly because Kronos could not look for them
     */
    public synchronized MonitoringResponse confirm(String id, List<ResourceType> notUsed, CurrentUser user) {
        managedOwner(id, user);
        Hosting hosting = monitoring.hosting(id).filter(found -> found.where() == Hosting.Where.GOOGLE_CLOUD)
                .orElseThrow(() -> PortalException.conflict("NOT_GOOGLE_CLOUD",
                        "Say first that the application runs on Google Cloud"));
        MonitoringTarget target = monitoring.settings(id).orElseThrow(() -> PortalException.conflict(
                "MONITORING_NOT_SET_UP", "Name the application's resources first"));
        for (ResourceType type : notUsed) {
            if (type != ResourceType.CLOUD_SQL && type != ResourceType.REDIS) {
                throw PortalException.invalid("INVALID_CONFIRMATION",
                        "Only Cloud SQL and Redis can be confirmed as not used");
            }
            if (target.resources().stream().anyMatch(resource -> resource.type() == type)) {
                throw PortalException.invalid("INVALID_CONFIRMATION",
                        type.label() + " is named, so the application uses it");
            }
        }
        List<ResourceType> unused = notUsed.stream().distinct().sorted().toList();
        monitoring.saveHosting(id, hosting.withConfirmation(
                new Hosting.Confirmation(user.email(), clock.instant(), target, hosting.notPart(), unused)));
        record(user, "INFRASTRUCTURE_CONFIRMED", id, target.resources().size() + " named, "
                + hosting.notPart().size() + " not part of the application"
                + (unused.isEmpty() ? "" : ", not used: " + unused.stream().map(ResourceType::label)
                        .collect(Collectors.joining(", "))));
        return find(id, user);
    }

    /** Only for administrators: official runs of this application then need no infrastructure evidence. */
    public synchronized MonitoringResponse approveOutside(String id, CurrentUser user) {
        managedOwner(id, user);
        requireAdmin(user);
        Hosting hosting = monitoring.hosting(id).filter(found -> found.where() == Hosting.Where.OUTSIDE_GOOGLE_CLOUD)
                .orElseThrow(() -> PortalException.conflict("NOT_OUTSIDE_GOOGLE_CLOUD",
                        "The application does not say that it runs outside Google Cloud"));
        monitoring.saveHosting(id, hosting.withPlatform(null)
                .withOutsideApproval(new Hosting.Approval(user.email(), clock.instant())));
        record(user, "OUTSIDE_GOOGLE_CLOUD_APPROVED", id, null);
        return find(id, user);
    }

    public synchronized MonitoringResponse withdrawOutside(String id, CurrentUser user) {
        managedOwner(id, user);
        requireAdmin(user);
        monitoring.hosting(id).filter(found -> found.outsideApproval() != null).ifPresent(hosting -> {
            monitoring.saveHosting(id, hosting.withOutsideApproval(null));
            record(user, "OUTSIDE_GOOGLE_CLOUD_WITHDRAWN", id, null);
        });
        return find(id, user);
    }

    private void record(CurrentUser user, String action, String applicationId, String detail) {
        audit.append(new AuditEntry(clock.instant(), user.email(), action, applicationId, null, detail));
    }

    /**
     * Decides at the start whether a run needs infrastructure evidence, and refuses an official run whose monitoring is
     * not ready, before anything is created (decision 108).
     */
    public synchronized EvidenceDecision evidence(String applicationId, String owner, Preset preset) {
        if (preset.category() != Preset.Category.OFFICIAL) {
            return EvidenceDecision.notRequired(EvidenceDecision.Basis.NOT_OFFICIAL);
        }
        if (!settings.enabled()) {
            return EvidenceDecision.notRequired(EvidenceDecision.Basis.MONITORING_OFF);
        }
        Optional<MonitoringTarget> target = monitoring.settings(applicationId);
        Optional<Hosting> hosting = monitoring.hosting(applicationId);
        Optional<AccessCheckResult> answer =
                monitoring.check(applicationId).flatMap(asked -> monitoring.checkResult(applicationId, asked));
        List<String> problems = officialProblems(owner, target, hosting, answer);
        if (!problems.isEmpty()) {
            throw PortalException.conflict("MONITORING_NOT_READY", "An official benchmark needs ready infrastructure "
                    + "monitoring of the application, so it was not started: " + String.join("; ", problems)
                    + ". Trial and custom benchmarks are possible without it");
        }
        return hosting.get().where() == Hosting.Where.OUTSIDE_GOOGLE_CLOUD
                ? EvidenceDecision.notRequired(EvidenceDecision.Basis.OUTSIDE_GOOGLE_CLOUD)
                : new EvidenceDecision(true, EvidenceDecision.Basis.GOOGLE_CLOUD);
    }

    /**
     * One line for each predefined role of Google that only reads: for every kind that can be named, also those that are
     * not, because the access check lists every kind in the project (decision 108).
     */
    private List<String> commands(Optional<MonitoringTarget> target, String action) {
        return target.map(found -> Stream.concat(Stream.of(METRICS_ROLE), Arrays.stream(ResourceType.values())
                        .filter(type -> type.limit() > 0).map(ResourceType::viewerRole)).distinct()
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
    public synchronized void applicationDeleted(String id) {
        remove(id);
        monitoring.deleteHosting(id);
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
                .forEach(request -> monitoring.saveRequest(request.withToken(newToken()).withTargetState(state)));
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
    public synchronized void runStarted(String runId, String applicationId, String owner, EvidenceDecision evidence) {
        if (!settings.enabled()) {
            return;
        }
        try {
            Optional<MonitoringTarget> target = monitoring.settings(applicationId);
            monitoring.saveRequest(new MonitoringRequest(VERSION, runId, newToken(),
                    target.isEmpty() ? TargetState.NOT_SET_UP
                            : isApproved(owner, target.get()) ? TargetState.INCLUDED : TargetState.NOT_APPROVED,
                    target.orElse(null), null, evidence.required()));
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
                    monitoring.saveRequest(request.withExecutions(windows(request.runId())));
                }
            } catch (KronosException e) {
                LOG.warn("{}: {}", request.runId(), e.getMessage());
            }
        }
    }

    /**
     * Asks Google again for what the evidence of an official run still lacks: every 6 hours, for 7 days after the load
     * (decision 108). The benchmark is not repeated, and what was read already is kept.
     */
    @Scheduled(fixedDelay = 300_000)
    public synchronized void retryMissingEvidence() {
        if (!settings.enabled()) {
            return;
        }
        Instant now = clock.instant();
        for (MonitoringRequest request : monitoring.requests()) {
            if (!request.evidenceRequired() || request.executions() == null
                    || request.targetState() != TargetState.INCLUDED) {
                continue;
            }
            try {
                Optional<MonitoringResult> result = monitoring.result(request).filter(MonitoringResult::finished);
                Optional<RunRecord> run = runs.find(request.runId());
                if (result.isEmpty() || run.isEmpty() || !isApproved(run.get().ownership().owner(), request.target())) {
                    continue;
                }
                List<Execution> executions = executions(request.runId());
                Instant next = OfficialRecords.nextRetry(executions, result.get(), now);
                if (next != null && !next.isAfter(now)
                        && !OfficialRecords.gaps(run.get().workloads(), executions, result.get()).isEmpty()) {
                    LOG.info("{}: asking again for missing evidence", request.runId());
                    monitoring.saveRequest(request.withToken(newToken()));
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
    public synchronized void runDeleted(String runId) {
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
        List<Execution> executions = hasEnded(run) ? executions(run.runId()) : List.of();
        OfficialStatus official = OfficialRecords.assess(run, executions, request, result, clock.instant());
        return new InfrastructureResponse(status,
                settings.enabled() && request.isPresent() && result.filter(MonitoringResult::finished).isEmpty(),
                result.map(MonitoringResult::nextAttemptAt).orElse(null), isMonitorRunning(),
                mine && again(run).request() != null, resources,
                result.map(found -> InfrastructureReport.kronos(request.get(), found)).orElse(null),
                executions, official);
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
            return new Again(new MonitoringRequest(VERSION, run.runId(), newToken(), TargetState.NOT_SET_UP, null,
                    windows, required(run)), null, null);
        }
        if (today.isEmpty()) {
            return Again.refused("MONITORING_NOT_SET_UP", "Infrastructure monitoring is turned off for this application");
        }
        if (!isApproved(run.ownership().owner(), target.get())) {
            return Again.refused("PROJECT_NOT_APPROVED",
                    "An administrator has to approve the project before Kronos reads anything there");
        }
        return new Again(new MonitoringRequest(VERSION, run.runId(), newToken(), TargetState.INCLUDED, target.get(),
                windows, required(run)), null, null);
    }

    private static boolean required(RunRecord run) {
        return run.ownership().evidence() != null && run.ownership().evidence().required();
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

package com.kronos.benchmark.portal.service.monitoring;

import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.DatabaseLink;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ProjectDiscovery;
import com.kronos.benchmark.core.model.monitoring.ResourceAccess;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.portal.dto.monitoring.ComponentStatus;
import com.kronos.benchmark.portal.dto.run.StartCondition;
import com.kronos.benchmark.portal.dto.run.StartCondition.Kind;
import com.kronos.benchmark.portal.dto.run.StartCondition.Who;
import com.kronos.benchmark.portal.dto.run.StartReadiness;
import com.kronos.benchmark.portal.model.monitoring.Hosting;
import com.kronos.benchmark.portal.model.monitoring.HostingLocation;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What an official run of one application needs from its infrastructure monitoring (decision 108): one answer for the
 * settings, for the page that offers the start, and for the start itself, so that they cannot disagree. On Google Cloud,
 * Cloud Run and Cloud SQL are required. An optional kind, such as Redis, only ever gives a warning.
 *
 * @param target         the named resources, or empty
 * @param hosting        where the application runs, or empty when nobody said it
 * @param approved       whether an administrator approved the named project
 * @param checking       whether an access check still waits for its answer
 * @param answer         the last answer for the settings of now, or empty
 * @param monitorRunning whether the monitor has given a sign of life
 * @param managed        whether the reader manages the application. Everybody else reads the names of its own resources
 *                       (decision 106), and only that something else is in the project
 */
record OfficialReadiness(
        Optional<MonitoringTarget> target, Optional<Hosting> hosting, boolean approved, boolean checking,
        Optional<AccessCheckResult> answer, boolean monitorRunning, boolean managed, Instant now) {

    /** What the last check says about access is used for this long. */
    static final Duration CHECK_VALID = Duration.ofMinutes(60);
    /** After a check that failed, somebody who wants to start can have the access checked again at the earliest after this. */
    static final Duration RETRY_AFTER = Duration.ofSeconds(30);

    /** Every kind that can be named, with its state. */
    List<ComponentStatus> components() {
        return Arrays.stream(ResourceType.values()).filter(type -> type.limit() > 0).map(this::component).toList();
    }

    /** Resources of a required kind that Google lists in the project, and that are neither named nor marked. */
    List<MonitoredResource> unnamed() {
        if (target.isEmpty() || answer.isEmpty() || answer.get().discovery() == null) {
            return List.of();
        }
        Set<MonitoredResource> known = new HashSet<>(target.get().resources());
        hosting.ifPresent(found -> known.addAll(found.notPart()));
        return answer.get().discovery().found().stream()
                .filter(resource -> resource.type().required() && !known.contains(resource)).toList();
    }

    /** Why an official run cannot start now, in sentences for whoever manages the application. Empty when it can. */
    List<String> problems() {
        return conditions(null, null).stream().filter(condition -> condition.state().blocks())
                .flatMap(condition -> condition.details().stream()).toList();
    }

    /** The reading of Google that an official run relies on. Null when the application does not run on Google Cloud. */
    StartReadiness.AccessCheck accessCheck() {
        if (!onGoogleCloud()) {
            return null;
        }
        return new StartReadiness.AccessCheck(needsCheck(), answer.map(AccessCheckResult::checkedAt).orElse(null),
                usableAnswer().map(found -> Duration.between(now, found.checkedAt().plus(CHECK_VALID)).toSeconds())
                        .orElse(0L));
    }

    /**
     * Whether a check that somebody asks for to start a run is worth it: there is no usable answer, or the last one was a
     * failure and is not from just now. A good answer is used for as long as it counts, because a new check would stop
     * everybody else for some seconds.
     */
    boolean mayCheckAgain() {
        return needsCheck() || canCheck() && failed() && !answer.get().checkedAt().plus(RETRY_AFTER).isAfter(now);
    }

    private boolean needsCheck() {
        return canCheck() && usableAnswer().isEmpty();
    }

    /** Kronos reads only in an approved project, and one check at a time. */
    private boolean canCheck() {
        return onGoogleCloud() && target.isPresent() && approved && monitorRunning && !checking;
    }

    private boolean onGoogleCloud() {
        return hosting.filter(found -> found.where() == HostingLocation.GOOGLE_CLOUD).isPresent();
    }

    private Optional<AccessCheckResult> usableAnswer() {
        return answer.filter(found -> !isExpired(found) && found.discovery() != null);
    }

    private boolean failed() {
        return components().stream().filter(ComponentStatus::required).map(ComponentStatus::state)
                .anyMatch(state -> state == ComponentStatus.State.ACCESS_DENIED
                        || state == ComponentStatus.State.MISCONFIGURED || state == ComponentStatus.State.UNAVAILABLE);
    }

    /**
     * @param manager who changes the settings
     * @param admin   who approves
     */
    List<StartCondition> conditions(Who manager, Who admin) {
        if (hosting.isEmpty()) {
            return List.of(new StartCondition(Kind.HOSTING, StartCondition.State.MISSING,
                    List.of("Say where the application runs. On Google Cloud, name its Cloud Run services and Cloud SQL "
                            + "instances there too"), manager));
        }
        return switch (hosting.get().where()) {
            case GOOGLE_CLOUD_UNSUPPORTED -> List.of(new StartCondition(Kind.HOSTING, StartCondition.State.INVALID,
                    List.of("Official monitoring is not supported for " + (hosting.get().platform() == null
                            || hosting.get().platform().isBlank() ? "this platform" : hosting.get().platform())
                            + " yet. Trial and custom benchmarks are possible"), null));
            case OUTSIDE_GOOGLE_CLOUD -> List.of(hosting.get().outsideApproval() != null
                    ? StartCondition.ready(Kind.HOSTING)
                    : new StartCondition(Kind.HOSTING, StartCondition.State.WAITING, List.of(
                            "An administrator has to confirm that the application runs outside Google Cloud"), admin));
            case GOOGLE_CLOUD -> googleCloud(manager, admin);
        };
    }

    private List<StartCondition> googleCloud(Who manager, Who admin) {
        List<StartCondition> conditions = new ArrayList<>();
        conditions.add(StartCondition.ready(Kind.HOSTING));
        conditions.add(target.isEmpty() ? new StartCondition(Kind.PROJECT, StartCondition.State.MISSING,
                List.of("Name the Google Cloud project of the application"), manager)
                : approved ? StartCondition.ready(Kind.PROJECT)
                : new StartCondition(Kind.PROJECT, StartCondition.State.WAITING,
                        List.of("An administrator has to approve the project"), admin));
        required(Kind.CLOUD_RUN, component(ResourceType.CLOUD_RUN), manager).ifPresent(conditions::add);
        required(Kind.CLOUD_SQL, component(ResourceType.CLOUD_SQL), manager).ifPresent(conditions::add);
        conditions.add(accessCheck(manager));
        conditions.add(target.filter(hosting.get()::confirms).isPresent() ? StartCondition.ready(Kind.CONFIRMATION)
                : new StartCondition(Kind.CONFIRMATION, StartCondition.State.MISSING, List.of("Confirm that no other "
                        + "Cloud Run service or Cloud SQL instance serves the application"), manager));
        conditions.add(monitorRunning ? StartCondition.ready(Kind.MONITOR)
                : new StartCondition(Kind.MONITOR, StartCondition.State.INVALID,
                        List.of("The monitor of Kronos is not running. Ask an administrator"), admin));
        conditions.add(optional(Kind.REDIS, component(ResourceType.REDIS), manager));
        return conditions;
    }

    /** Empty while the kind is only not checked: the access check always blocks then, and one cause is said once. */
    private static Optional<StartCondition> required(Kind kind, ComponentStatus component, Who manager) {
        return switch (component.state()) {
            case READY -> Optional.of(StartCondition.ready(kind));
            case NOT_CONFIGURED -> Optional.of(
                    new StartCondition(kind, StartCondition.State.MISSING, component.problems(), manager));
            case NOT_CHECKED -> Optional.empty();
            case ACCESS_DENIED, MISCONFIGURED, UNAVAILABLE -> Optional.of(
                    new StartCondition(kind, StartCondition.State.INVALID, component.problems(), manager));
        };
    }

    private static StartCondition optional(Kind kind, ComponentStatus component, Who manager) {
        return switch (component.state()) {
            case READY -> StartCondition.ready(kind);
            case NOT_CONFIGURED -> new StartCondition(kind, StartCondition.State.OPTIONAL,
                    List.of("Not configured. Official benchmarks do not need it"), null);
            case NOT_CHECKED -> new StartCondition(kind, StartCondition.State.OPTIONAL,
                    List.of("Configured, and not checked yet. Official benchmarks do not need it"), null);
            case ACCESS_DENIED, MISCONFIGURED, UNAVAILABLE -> {
                List<String> details = new ArrayList<>(component.problems());
                details.add("The benchmark can start without it. Its measurements will be missing in the report");
                yield new StartCondition(kind, StartCondition.State.WARNING, details, manager);
            }
        };
    }

    private StartCondition accessCheck(Who manager) {
        if (checking) {
            return new StartCondition(Kind.ACCESS_CHECK, StartCondition.State.WAITING,
                    List.of("Kronos is checking the access. This takes some seconds"), null);
        }
        if (answer.isEmpty()) {
            return new StartCondition(Kind.ACCESS_CHECK, StartCondition.State.MISSING, List.of("Check the access"),
                    manager);
        }
        if (isExpired(answer.get())) {
            return new StartCondition(Kind.ACCESS_CHECK, StartCondition.State.INVALID, List.of("The last access check is "
                    + "older than " + CHECK_VALID.toMinutes() + " minutes. Check the access again"), manager);
        }
        if (answer.get().discovery() == null) {
            return new StartCondition(Kind.ACCESS_CHECK, StartCondition.State.INVALID,
                    List.of("Check the access again: the last check is from an older Kronos"), manager);
        }
        return StartCondition.ready(Kind.ACCESS_CHECK);
    }

    private boolean isExpired(AccessCheckResult check) {
        return check.checkedAt().plus(CHECK_VALID).isBefore(now);
    }

    private ComponentStatus component(ResourceType type) {
        boolean named = target.stream().flatMap(found -> found.resources().stream())
                .anyMatch(resource -> resource.type() == type);
        Optional<AccessCheckResult> check = answer.filter(found -> !isExpired(found));
        List<String> problems = new ArrayList<>();
        if (!named) {
            if (type.required()) {
                problems.add(type == ResourceType.CLOUD_SQL
                        ? "Name at least one Cloud SQL instance: the database of the application"
                        : "Name at least one " + type.label() + ": the compute that serves the application");
                check.ifPresent(found -> problems.addAll(notNamed(type, found)));
            }
            return new ComponentStatus(type, type.required(), ComponentStatus.State.NOT_CONFIGURED, problems);
        }
        if (check.isEmpty()) {
            return new ComponentStatus(type, type.required(), ComponentStatus.State.NOT_CHECKED, problems);
        }
        ComponentStatus.State state = ComponentStatus.State.READY;
        for (ResourceAccess entry : check.get().resources()) {
            if (entry.resource().type() == type && !entry.readable()) {
                state = worse(state, stateOf(reason(entry)));
                problems.add(unreadable(entry));
            }
        }
        if (type.required()) {
            MissingReason unlisted = Optional.ofNullable(check.get().discovery())
                    .map(discovery -> discovery.unlisted().get(type)).orElse(null);
            // Usually the named resource cannot be read for the same reason, and that is said already.
            if (unlisted != null && problems.isEmpty()) {
                state = worse(state, stateOf(unlisted));
                problems.add(unlisted(type, unlisted));
            }
            List<String> notNamed = notNamed(type, check.get());
            if (!notNamed.isEmpty()) {
                state = worse(state, ComponentStatus.State.MISCONFIGURED);
                problems.addAll(notNamed);
            }
        }
        return new ComponentStatus(type, type.required(), state, problems);
    }

    /** The first thing to correct decides what is shown. */
    private static ComponentStatus.State worse(ComponentStatus.State one, ComponentStatus.State other) {
        if (one == ComponentStatus.State.READY || other == ComponentStatus.State.ACCESS_DENIED) {
            return other;
        }
        return one;
    }

    private static ComponentStatus.State stateOf(MissingReason reason) {
        return switch (reason) {
            case NO_PERMISSION -> ComponentStatus.State.ACCESS_DENIED;
            case NOT_FOUND -> ComponentStatus.State.MISCONFIGURED;
            case API_DISABLED, NOT_YET_VISIBLE, NO_DATA, ERROR -> ComponentStatus.State.UNAVAILABLE;
        };
    }

    private static MissingReason reason(ResourceAccess entry) {
        return entry.configuration() != null ? entry.configuration() : entry.metrics();
    }

    private static String unreadable(ResourceAccess entry) {
        ResourceType type = entry.resource().type();
        String what = type.label() + " " + entry.resource().name();
        return switch (reason(entry)) {
            case NO_PERMISSION -> "Kronos has no permission to read " + (entry.configuration() != null
                    ? what + ". Give it the role " + type.viewerRole()
                    : "the measurements of " + what + ". Give it the role roles/monitoring.viewer")
                    + ", then check again";
            case NOT_FOUND -> "Google does not find " + what + ". Correct the project, the name"
                    + (type.regional() ? " or the region" : "") + ", then check again";
            case API_DISABLED -> "Google says that the API for " + what + " is disabled in the project. Enable the API, "
                    + "then check again";
            case NOT_YET_VISIBLE, NO_DATA, ERROR -> "Google did not answer for " + what + ". Check again in a few minutes";
        };
    }

    private static String unlisted(ResourceType type, MissingReason reason) {
        return switch (reason) {
            case NO_PERMISSION -> "Kronos has no permission to list every " + type.label() + " of the project. Give it "
                    + "the role " + type.viewerRole() + ", then check again";
            case API_DISABLED -> "Google says that the API for every " + type.label() + " is disabled in the project. "
                    + "Enable the API, then check again";
            case NOT_FOUND, NOT_YET_VISIBLE, NO_DATA, ERROR -> "Google did not list every " + type.label()
                    + " of the project. Check again in a few minutes";
        };
    }

    /** What serves the application, or may do so, and is not named: linked databases, and what the project holds. */
    private List<String> notNamed(ResourceType type, AccessCheckResult check) {
        ProjectDiscovery discovery = check.discovery();
        if (discovery == null || target.isEmpty()) {
            return List.of();
        }
        List<String> problems = new ArrayList<>();
        if (type == ResourceType.CLOUD_SQL) {
            for (DatabaseLink link : discovery.linked()) {
                String connects = "Cloud Run service " + link.service() + " connects to "
                        + (managed ? "Cloud SQL instance " + link.instance() : "a Cloud SQL instance");
                if (!link.projectId().equals(target.get().projectId())) {
                    problems.add(connects + " in another project. Kronos reads one project per application, so official "
                            + "benchmarks of it are not possible yet");
                } else if (!target.get().resources().contains(
                        new MonitoredResource(ResourceType.CLOUD_SQL, link.instance(), null))) {
                    problems.add(connects + ", which is not named");
                }
            }
        }
        unnamed().stream().filter(resource -> resource.type() == type).forEach(resource -> problems.add(managed
                ? type.label() + " " + resource.name()
                        + (resource.region() == null ? "" : " (" + resource.region() + ")")
                        + " is in the project, but neither named nor marked as not part of this application"
                : "At least one " + type.label() + " of the project is neither named nor marked as not part of this "
                        + "application. Its owner sees which one in the infrastructure monitoring"));
        // Without names, several resources give the same sentence.
        return problems.stream().distinct().toList();
    }
}

package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.mapper.CheckedConfiguration;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.mapper.LoadedConfiguration;
import com.kronos.benchmark.core.model.configuration.ManagementAuth;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.validator.ConfigurationValidator;
import com.kronos.benchmark.core.validator.FinishedParts;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.core.validator.InvalidConfigurationException;
import com.kronos.benchmark.core.validator.OfficialPrice;
import com.kronos.benchmark.core.validator.TargetOrigin;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.dto.application.ApplicationAccess;
import com.kronos.benchmark.portal.dto.application.ApplicationResponse;
import com.kronos.benchmark.portal.dto.application.ApplicationSummary;
import com.kronos.benchmark.portal.dto.application.ApplicationSummary.LastRun;
import com.kronos.benchmark.portal.dto.application.ApplicationTarget;
import com.kronos.benchmark.portal.dto.application.TargetStatus;
import com.kronos.benchmark.portal.dto.monitoring.MonitoringStatus;
import com.kronos.benchmark.portal.dto.run.RunCases;
import com.kronos.benchmark.portal.dto.run.StartCondition;
import com.kronos.benchmark.portal.dto.run.StartCondition.Kind;
import com.kronos.benchmark.portal.dto.run.StartCondition.State;
import com.kronos.benchmark.portal.dto.run.StartCondition.Who;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.mapper.ApplicationMapper;
import com.kronos.benchmark.portal.model.AuditEntry;
import com.kronos.benchmark.portal.model.AuthMode;
import com.kronos.benchmark.portal.model.application.ApplicationOwner;
import com.kronos.benchmark.portal.model.application.ApplicationRole;
import com.kronos.benchmark.portal.model.application.ReadyApplication;
import com.kronos.benchmark.portal.model.application.StoredApplication;
import com.kronos.benchmark.portal.model.application.TargetApproval;
import com.kronos.benchmark.portal.model.run.RunRecord;
import com.kronos.benchmark.portal.repository.ApplicationRepository;
import com.kronos.benchmark.portal.repository.AuditRepository;
import com.kronos.benchmark.portal.repository.ManagementKeyRepository;
import com.kronos.benchmark.portal.repository.MonitoringRepository;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.repository.TargetApprovalRepository;
import com.kronos.benchmark.portal.security.CurrentUser;
import com.kronos.benchmark.portal.security.RunAccess;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Saves and checks the configurations of applications. An application belongs to the person who created it. That person
 * and administrators manage it. The owner can give registered participants, one, several or all of them, the role of a
 * runner or a viewer for the application and all its runs (decision 106). For everybody else it does not exist.
 */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ApplicationService {

    private static final String NOT_ALLOWED = "Only https:// addresses on port 443 can be benchmarked here";

    private final ApplicationRepository applications;
    private final ManagementKeyRepository keys;
    private final RunRepository runs;
    private final TargetApprovalRepository approvals;
    private final MonitoringRepository monitoring;
    private final RunAccess access;
    private final AuditRepository audit;
    private final AdminService admin;
    private final Clock clock;
    private final ApplicationMapper mapper;
    private final PortalProperties properties;
    private final ConfigurationReader reader = new ConfigurationReader();

    public List<ApplicationSummary> findAll(CurrentUser user) {
        List<RunRecord> all = runsOf(user);
        return applications.findAll().stream()
                .filter(stored -> mayUse(stored, user))
                .map(stored -> describe(stored, all, user)).toList();
    }

    public ApplicationResponse find(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        // Runners and viewers get no copy of the setup: it is the owner's work.
        return new ApplicationResponse(describe(stored, runsOf(user), user),
                user.manages(stored.owner()) ? stored.configuration() : null);
    }

    /** The last runs of an application tell only about runs whose report the person may read. */
    private List<RunRecord> runsOf(CurrentUser user) {
        return runs.findAll().stream().filter(run -> access.readsReport(run, user)).toList();
    }

    /**
     * Saves a configuration, also an unfinished one: parts may be missing, and there may be mistakes in the meaning.
     * Nothing else in its structure may be wrong, and it may not set login headers. Unknown fields and such headers
     * could hold credentials, and those must not reach the shared volume.
     *
     * @param basedOn the revision that was changed, or null
     * @param isNew   whether the person wants to create the application. In a shared deployment one of the two is needed.
     *                Locally, where one person works, a request with neither replaces what is there
     */
    public synchronized ApplicationResponse save(
            String id, String configuration, String basedOn, boolean isNew, CurrentUser user) {
        CheckedConfiguration checked = reader.check(configuration);
        List<ValidationIssue> refusals = saveRefusals(checked);
        if (!refusals.isEmpty()) {
            throw PortalException.invalidConfiguration("The configuration was not saved", refusals);
        }
        if (!applicationField(checked.document(), "id").equals(id)) {
            throw PortalException.invalid("OTHER_ID", "The configuration belongs to another application ID");
        }
        refuseOverwriting(id, basedOn, isNew, user);
        if (applications.owner(id).isEmpty() && applications.find(id).isEmpty()) {
            applications.saveOwner(id, new ApplicationOwner(user.email(), clock.instant()));
        }
        applications.save(id, configuration);
        return find(id, user);
    }

    private void refuseOverwriting(String id, String basedOn, boolean isNew, CurrentUser user) {
        Optional<StoredApplication> existing = applications.find(id);
        Optional<ApplicationOwner> creator = applications.owner(id);
        if (existing.isPresent() && !user.manages(creator.map(ApplicationOwner::owner).orElse(null))
                && access.role(id, user).isPresent()) {
            throw PortalException.forbidden("Only the owner of this application can change it");
        }
        if ((existing.isPresent() || creator.isPresent())
                && !user.manages(creator.map(ApplicationOwner::owner).orElse(null))) {
            throw PortalException.conflict("ID_TAKEN", "The application ID \"" + id
                    + "\" belongs to somebody else. Choose another ID");
        }
        if (isNew) {
            if (existing.isPresent()) {
                throw PortalException.conflict("ID_EXISTS",
                        "An application with the ID \"" + id + "\" exists already. Open it, or choose another ID");
            }
        } else if (basedOn != null) {
            if (existing.isEmpty()) {
                throw PortalException.outdated("This application was deleted in the meantime");
            }
            if (!existing.get().revision().equals(basedOn)) {
                throw PortalException.outdated("This application was changed somewhere else since you opened it, so "
                        + "nothing was saved. Export your version if you need it, then open the application again");
            }
        } else if (properties.auth().mode() == AuthMode.IAP) {
            throw PortalException.revisionRequired();
        }
    }

    /**
     * An administrator confirms that the owner of this application may send load to its destination. It holds for all
     * applications of this owner at the same destination, and no run needs it again.
     *
     * @param origin the destination that the administrator has seen
     */
    public synchronized ApplicationResponse approveTarget(String id, String origin, CurrentUser user) {
        ApplicationTarget target = targetForDecision(id, user);
        admin.requireFreshParticipants();
        if (!origin.equals(target.origin())) {
            throw PortalException.conflict("TARGET_CHANGED",
                    "The address of this application was changed in the meantime. Look at the new destination first");
        }
        if (target.status() == TargetStatus.NOT_ALLOWED) {
            throw PortalException.invalid("TARGET_NOT_ALLOWED", NOT_ALLOWED);
        }
        approvals.save(new TargetApproval(stored(id, user).owner(), origin, user.email(), clock.instant()));
        record(user, "TARGET_APPROVED", id, origin, null);
        return find(id, user);
    }

    /** New benchmarks at this destination are refused from now on. One that runs goes on, and cleanups stay possible. */
    public synchronized ApplicationResponse revokeTarget(String id, CurrentUser user) {
        ApplicationTarget target = targetForDecision(id, user);
        if (target.origin() != null) {
            approvals.delete(stored(id, user).owner(), target.origin());
            record(user, "TARGET_REVOKED", id, target.origin(), null);
        }
        return find(id, user);
    }

    private ApplicationTarget targetForDecision(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        if (!user.admin()) {
            throw PortalException.forbidden("Only an administrator can approve targets");
        }
        return target(stored.owner(), applicationField(reader.check(stored.configuration()).document(), "baseUrl"));
    }

    private ApplicationTarget target(String owner, String baseUrl) {
        Optional<TargetOrigin> origin = TargetOrigin.of(baseUrl);
        String text = origin.map(TargetOrigin::toString).orElse(null);
        if (properties.auth().mode() != AuthMode.IAP) {
            return new ApplicationTarget(text, TargetStatus.NOT_NEEDED, null, null);
        }
        if (origin.isEmpty()) {
            return new ApplicationTarget(null, TargetStatus.NO_ADDRESS, null, null);
        }
        if (!origin.get().isStandardHttps()) {
            return new ApplicationTarget(text, TargetStatus.NOT_ALLOWED, null, null);
        }
        return approvals.find(owner, text)
                .map(mapper::toApprovedTarget)
                .orElseGet(() -> new ApplicationTarget(text, TargetStatus.WAITING, null, null));
    }

    public synchronized void saveKey(String id, String key, CurrentUser user) {
        if (!HeaderRules.isValidValue(key)) {
            throw PortalException.invalid("INVALID_KEY", "The key has characters that are not allowed in a header");
        }
        String baseUrl = applicationField(reader.check(managed(id, user).configuration()).document(), "baseUrl");
        if (baseUrl.isEmpty()) {
            throw PortalException.invalid("NO_ADDRESS", "Enter the address first. The key is kept only for this address");
        }
        keys.save(id, baseUrl, key);
    }

    /** The address in the saved configuration of today, or an empty text when it has none. For those who may use it. */
    public String baseUrl(String id, CurrentUser user) {
        return applicationField(reader.check(stored(id, user).configuration()).document(), "baseUrl");
    }

    /** Refuses whoever may not manage the application: 403 for who may use it, 404 for everybody else. */
    public void requireManaged(String id, CurrentUser user) {
        managed(id, user);
    }

    /** The owner of an application that this person may manage, or null when none is known. Refuses everybody else. */
    public String managedOwner(String id, CurrentUser user) {
        return managed(id, user).owner();
    }

    /**
     * Removes the key first: a configuration without a key is harmless, a key without its configuration is lost. The
     * owner stays, so the ID stays reserved, but nobody may use the application any more.
     */
    public synchronized void delete(String id, CurrentUser user) {
        managed(id, user);
        keys.delete(id);
        applications.delete(id);
        applications.owner(id).filter(ApplicationOwner::isShared)
                .ifPresent(owner -> applications.saveOwner(id, owner.withoutSharing()));
        record(user, "APPLICATION_DELETED", id, null, null);
    }

    /** Who may use the application besides its owner, for those who manage it. */
    public ApplicationAccess access(String id, Set<String> participants, CurrentUser user) {
        StoredApplication stored = managed(id, user);
        ApplicationOwner owner = ownerFile(id);
        return mapper.toAccess(owner, participants.stream()
                .filter(email -> !email.equals(stored.owner()))
                .filter(email -> owner.grant(email).isEmpty())
                .sorted().toList());
    }

    /**
     * Gives one or several registered participants a role, or changes it. All are checked first: when one cannot get
     * it, nobody does. Changing the application, its key, its access and the sharing of its reports stay with the owner
     * and the administrators. Granting the same role twice changes nothing.
     */
    public synchronized ApplicationAccess grant(
            String id, Collection<String> emails, ApplicationRole role, Set<String> participants, CurrentUser user) {
        StoredApplication stored = managed(id, user);
        requireGrantable(role);
        List<String> refused = emails.stream()
                .filter(email -> !participants.contains(email) || email.equals(stored.owner())).toList();
        if (!refused.isEmpty()) {
            throw PortalException.invalid("NOT_A_PARTICIPANT", "Only registered participants other than the owner can "
                    + "get a role: " + String.join(", ", refused));
        }
        ApplicationOwner owner = ownerFile(id);
        for (String email : emails.stream().distinct().toList()) {
            boolean same = owner.grant(email).filter(grant -> grant.role() == role).isPresent()
                    && !owner.isExcluded(email);
            if (!same) {
                owner = owner.granted(email, role, clock.instant(), user.email());
                applications.saveOwner(id, owner);
                record(user, "ACCESS_GRANTED", id, email, role.name());
            }
        }
        return access(id, participants, user);
    }

    /**
     * Ends the access of one person to the application and all its runs. While it is shared with all, the person is
     * excluded from that too. Runs that person started keep running; the person can still follow, stop and clean them
     * up until they are finished and clean, but no longer read their reports.
     */
    public synchronized ApplicationAccess revoke(
            String id, String email, Set<String> participants, CurrentUser user) {
        managed(id, user);
        ApplicationOwner owner = ownerFile(id);
        boolean known = owner.grant(email).isPresent() || owner.everyone() != null && !owner.isExcluded(email);
        if (known) {
            applications.saveOwner(id, owner.revoked(email, clock.instant(), user.email()));
            record(user, "ACCESS_REVOKED", id, email, owner.everyone() != null ? "excluded from all participants" : null);
        }
        return access(id, participants, user);
    }

    /** Shares the application with every registered participant, also those registered later, in this role. */
    public synchronized ApplicationAccess shareWithEveryone(
            String id, ApplicationRole role, Set<String> participants, CurrentUser user) {
        managed(id, user);
        requireGrantable(role);
        ApplicationOwner owner = ownerFile(id);
        if (owner.everyone() == null || owner.everyone().role() != role) {
            applications.saveOwner(id, owner.sharedWithEveryone(role, clock.instant(), user.email()));
            record(user, "SHARED_WITH_ALL", id, null, role.name());
        }
        return access(id, participants, user);
    }

    /** Ends the sharing with all. Direct grants and exclusions stay. */
    public synchronized ApplicationAccess unshareWithEveryone(String id, Set<String> participants, CurrentUser user) {
        managed(id, user);
        ApplicationOwner owner = ownerFile(id);
        if (owner.everyone() != null) {
            applications.saveOwner(id, owner.notSharedWithEveryone());
            record(user, "UNSHARED_WITH_ALL", id, null, null);
        }
        return access(id, participants, user);
    }

    private static void requireGrantable(ApplicationRole role) {
        if (role == null || !role.isGrantable()) {
            throw PortalException.invalid("INVALID_ROLE", "Choose the role RUNNER or VIEWER");
        }
    }

    private ApplicationOwner ownerFile(String id) {
        return applications.owner(id).orElseThrow(() -> PortalException.notFound("This application"));
    }

    public void record(CurrentUser user, String action, String applicationId, String subject, String detail) {
        audit.append(new AuditEntry(clock.instant(), user.email(), action, applicationId, subject, detail));
    }

    /**
     * A configuration that can be used for a benchmark, at a destination that may be used, for somebody who may start
     * runs of it: a viewer may not.
     */
    public ReadyApplication requireReady(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        requireRunner(id, user);
        LoadedConfiguration loaded = requireValid(stored);
        String baseUrl = loaded.configuration().application().baseUrl();
        requireKey(id, loaded.configuration().managementAuth().needsKey(), baseUrl);
        requireTarget(stored.owner(), baseUrl);
        return new ReadyApplication(loaded, stored.owner());
    }

    public void requireMayStart(String id, CurrentUser user) {
        stored(id, user);
        requireRunner(id, user);
    }

    /** Whether the person may start runs of it. Whoever may not has no need for the other conditions. */
    public StartCondition roleCondition(String id, CurrentUser user) {
        stored(id, user);
        return StartChecks.of(Kind.ROLE, State.INVALID, Who.OWNER, () -> requireRunner(id, user));
    }

    /**
     * What {@link #requireReady} looks at besides the role, each with its own answer instead of only the first refusal.
     * Only for who may start runs of it.
     */
    public List<StartCondition> startConditions(String id, Preset preset, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        CheckedConfiguration checked = reader.check(stored.configuration());
        String baseUrl = applicationField(checked.document(), "baseUrl");
        Who manager = StartChecks.manager(stored.owner(), user);
        long mistakes = checked.issues().stream().filter(ValidationIssue::isError).count();
        List<StartCondition> conditions = new ArrayList<>();
        if (mistakes == 0) {
            conditions.add(StartCondition.ready(Kind.CONFIGURATION));
            if (preset.isOfficial()) {
                conditions.add(StartChecks.of(Kind.PRICE, State.INVALID, manager,
                        () -> requireOfficialPrice(preset, requireValid(stored))));
            }
        } else {
            conditions.add(new StartCondition(Kind.CONFIGURATION, State.INVALID, List.of((mistakes == 1
                    ? "One part of the configuration is missing or wrong. " : mistakes
                    + " parts of the configuration are missing or wrong. ") + "My App shows each one"), manager));
        }
        conditions.add(StartChecks.of(Kind.KEY, State.MISSING, manager,
                () -> requireKey(id, needsKey(checked.document()), baseUrl)));
        TargetStatus target = target(stored.owner(), baseUrl).status();
        // Without an address the configuration is unfinished, and that is said above.
        if (target != TargetStatus.NO_ADDRESS) {
            boolean waiting = target == TargetStatus.WAITING;
            conditions.add(StartChecks.of(Kind.TARGET, waiting ? State.WAITING : State.INVALID,
                    waiting ? StartChecks.administrator(user) : manager, () -> requireTarget(stored.owner(), baseUrl)));
        }
        return conditions;
    }

    private void requireRunner(String id, CurrentUser user) {
        if (access.role(id, user).filter(role -> role.atLeast(ApplicationRole.RUNNER)).isEmpty()) {
            throw PortalException.forbidden("You may read the reports of this application, but not start runs of it. "
                    + "Ask its owner for the role of a runner");
        }
    }

    private LoadedConfiguration requireValid(StoredApplication stored) {
        try {
            return reader.read(stored.configuration());
        } catch (InvalidConfigurationException e) {
            throw PortalException.invalidConfiguration("Correct the configuration under My App first", e.issues());
        }
    }

    /** Official presets are in US dollars. The price itself is known only after Seed, and is checked there. */
    public void requireOfficialPrice(Preset preset, LoadedConfiguration loaded) {
        try {
            OfficialPrice.check(preset, loaded.configuration().money());
        } catch (InvalidConfigurationException e) {
            throw PortalException.invalidConfiguration("This preset cannot run with the configuration", e.issues());
        }
    }

    private void requireKey(String id, boolean needed, String baseUrl) {
        if (needed && !keys.isSaved(id, baseUrl)) {
            throw PortalException.invalid("NO_KEY", "Enter the management key for this address under My App, step Connection, "
                    + "or choose there that Seed, Audit and Cleanup need none");
        }
    }

    private void requireTarget(String owner, String baseUrl) {
        ApplicationTarget target = target(owner, baseUrl);
        switch (target.status()) {
            case NOT_NEEDED, APPROVED -> { }
            case WAITING -> throw PortalException.conflict("TARGET_NOT_APPROVED", "An administrator has to approve "
                    + target.origin() + " once before Kronos sends load to it");
            case NOT_ALLOWED, NO_ADDRESS -> throw PortalException.invalid("TARGET_NOT_ALLOWED", NOT_ALLOWED);
        }
    }

    /** The owner, for what belongs to the application. Null when nobody is known. */
    public String ownerOf(String id, CurrentUser user) {
        return stored(id, user).owner();
    }

    /** An application that the person may use: manage it, or have a role on it. */
    private StoredApplication stored(String id, CurrentUser user) {
        return applications.find(id)
                .filter(stored -> mayUse(stored, user))
                .orElseThrow(() -> PortalException.notFound("This application"));
    }

    private StoredApplication managed(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        if (!user.manages(stored.owner())) {
            throw PortalException.forbidden("Only the owner of this application or an administrator can do this");
        }
        return stored;
    }

    /** Whether the person has any role on this application: owner, administrator, runner or viewer. */
    public boolean mayUse(String id, CurrentUser user) {
        return applications.find(id).filter(stored -> mayUse(stored, user)).isPresent();
    }

    private boolean mayUse(StoredApplication stored, CurrentUser user) {
        return user.manages(stored.owner()) || access.role(stored.id(), user).isPresent();
    }

    private ApplicationSummary describe(StoredApplication stored, List<RunRecord> all, CurrentUser user) {
        CheckedConfiguration checked = reader.check(stored.configuration());
        String baseUrl = applicationField(checked.document(), "baseUrl");
        boolean managed = user.manages(stored.owner());
        return ApplicationSummary.builder()
                .id(stored.id())
                .name(applicationField(checked.document(), "name"))
                .baseUrl(baseUrl)
                .updatedAt(stored.updatedAt())
                .revision(stored.revision())
                .owner(stored.owner())
                .target(target(stored.owner(), baseUrl))
                .valid(checked.issues().stream().noneMatch(ValidationIssue::isError))
                .keyNeeded(needsKey(checked.document()))
                .keySaved(keys.isSaved(stored.id(), baseUrl))
                .issues(checked.issues())
                .lastRuns(lastRuns(stored.id(), checked.document(), keys.savedAt(stored.id(), baseUrl), all))
                .managed(managed)
                .role(access.role(stored.id(), user).orElse(null))
                .sharing(managed ? applications.owner(stored.id()).map(mapper::toSharing)
                        .orElse(ApplicationSummary.Sharing.NONE) : null)
                .monitoring(properties.monitoring().enabled() && managed
                        ? monitoringStatus(stored.id(), stored.owner()) : null)
                .build();
    }

    public MonitoringStatus monitoringStatus(String id, String owner) {
        return monitoring.settings(id)
                .map(target -> monitoring.approval(owner, target.projectId()).isPresent() ? MonitoringStatus.APPROVED
                        : MonitoringStatus.WAITING)
                .orElse(MonitoringStatus.NOT_SET_UP);
    }

    /** The response cases a run tested, and whether the application has changed since. */
    public RunCases cases(RunRecord run) {
        Optional<StoredApplication> stored =
                run.applicationId() == null ? Optional.empty() : applications.find(run.applicationId());
        boolean outdated = stored.map(application -> {
            JsonNode current = reader.check(application.configuration()).document();
            return isOutdated(run, current, keys.savedAt(application.id(), applicationField(current, "baseUrl")));
        }).orElse(true);
        Map<String, List<RunCases.Case>> operations = new LinkedHashMap<>();
        JsonNode tested = run.configuration() == null ? null : run.configuration().path("operations");
        for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
            JsonNode outcomes = tested == null ? null : tested.path(type.id()).path("outcomes");
            if (outcomes != null && outcomes.isArray()) {
                List<RunCases.Case> cases = new ArrayList<>();
                for (JsonNode outcome : outcomes) {
                    cases.add(new RunCases.Case(text(outcome.path("as")), text(outcome.path("reason"))));
                }
                operations.put(type.id(), List.copyOf(cases));
            }
        }
        return new RunCases(run.runId(), outdated, operations);
    }

    private static String text(JsonNode node) {
        return node.isString() ? node.asString() : null;
    }

    private static boolean isOutdated(RunRecord run, JsonNode current, Optional<Instant> keySavedAt) {
        boolean sameKey = !needsKey(current) || keySavedAt.isPresent() && !keySavedAt.get().isAfter(run.requestedAt());
        return !sameKey || run.configuration() == null || !isSameSetup(run.configuration(), current);
    }

    /** @param all all runs, newest first */
    private List<LastRun> lastRuns(
            String id, JsonNode current, Optional<Instant> keySavedAt, List<RunRecord> all) {
        Map<Preset, LastRun> last = new EnumMap<>(Preset.class);
        for (RunRecord run : all) {
            if (id.equals(run.applicationId()) && run.preset() != null && run.status() != null
                    && run.status().state() == RunState.FINISHED) {
                last.putIfAbsent(run.preset(), mapper.toLastRun(run, isOutdated(run, current, keySavedAt)));
            }
        }
        return List.copyOf(last.values());
    }

    /** Compares everything that influences a run. The name is only for people. */
    private static boolean isSameSetup(JsonNode one, JsonNode other) {
        return withoutNames(one).equals(
                (a, b) -> a.isNumber() && b.isNumber() ? a.decimalValue().compareTo(b.decimalValue())
                        : a.equals(b) ? 0 : 1,
                withoutNames(other));
    }

    private static JsonNode withoutNames(JsonNode document) {
        JsonNode copy = document.deepCopy();
        if (copy instanceof ObjectNode configuration) {
            configuration.remove("$schema");
        }
        if (copy.path("application") instanceof ObjectNode application) {
            application.remove("name");
        }
        return copy;
    }

    /**
     * Why {@link #save} refuses a configuration, apart from its application ID; empty when it would save it. A structure
     * with findings other than missing parts comes first, then login headers. The preview reports the same.
     */
    public static List<ValidationIssue> saveRefusals(CheckedConfiguration checked) {
        if (!checked.wellFormed() && !checked.unfinished()) {
            return checked.issues().stream().filter(issue -> issue.missing() == null).toList();
        }
        return loginHeaders(checked);
    }

    private static List<ValidationIssue> loginHeaders(CheckedConfiguration checked) {
        List<ValidationIssue> issues = new ArrayList<>();
        for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
            String headers = FinishedParts.operation(type) + "/headers";
            checked.document().at(headers).propertyNames().stream()
                    .filter(name -> ConfigurationValidator.isLoginHeader(checked.parts().configuration(), name))
                    .forEach(name -> issues.add(ValidationIssue.error(headers + "/" + name,
                            "\"" + name + "\" is a login header, so its value is not saved",
                            "Remove it. Kronos adds the login of each user by itself")));
        }
        return issues;
    }

    /** Whether Seed, Audit and Cleanup need a key. Only a clear "NONE" says no. */
    private static boolean needsKey(JsonNode document) {
        return !ManagementAuth.Type.NONE.name().equals(document.at("/managementAuth/type").asString(""));
    }

    private static String applicationField(JsonNode document, String name) {
        return document.path("application").path(name).asString("");
    }
}

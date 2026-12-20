package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.configuration.ManagementAuth;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.validator.ConfigurationValidator;
import com.kronos.benchmark.core.validator.FinishedParts;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.core.validator.TargetOrigin;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.dto.response.ApplicationAccess;
import com.kronos.benchmark.portal.dto.response.ApplicationResponse;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary.LastRun;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary.Target;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary.TargetStatus;
import com.kronos.benchmark.portal.dto.response.MonitoringStatus;
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.ApplicationOwner;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.model.StoredApplication;
import com.kronos.benchmark.portal.model.TargetApproval;
import com.kronos.benchmark.portal.repository.ApplicationRepository;
import com.kronos.benchmark.portal.repository.ManagementKeyRepository;
import com.kronos.benchmark.portal.repository.MonitoringRepository;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.repository.TargetApprovalRepository;
import com.kronos.benchmark.portal.security.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Saves and checks the configurations of applications. An application belongs to the person who created it. That person
 * and administrators manage it. The owner can let selected participants use it: open it and start runs of it, without
 * changing it. For everybody else it does not exist.
 */
@Service
public class ApplicationService {

    private static final String NOT_ALLOWED = "Only https:// addresses on port 443 can be benchmarked here";

    private final ApplicationRepository applications;
    private final ManagementKeyRepository keys;
    private final RunRepository runs;
    private final TargetApprovalRepository approvals;
    private final MonitoringRepository monitoring;
    private final Clock clock;
    private final boolean shared;
    private final boolean monitored;
    private final ConfigurationReader reader = new ConfigurationReader();

    ApplicationService(ApplicationRepository applications, ManagementKeyRepository keys, RunRepository runs,
            TargetApprovalRepository approvals, MonitoringRepository monitoring, Clock clock,
            PortalProperties properties) {
        this.applications = applications;
        this.keys = keys;
        this.runs = runs;
        this.approvals = approvals;
        this.monitoring = monitoring;
        this.clock = clock;
        this.shared = properties.auth().mode() == AuthMode.IAP;
        this.monitored = properties.monitoring().enabled();
    }

    public List<ApplicationSummary> findAll(CurrentUser user) {
        List<RunRecord> all = runsOf(user);
        return applications.findAll().stream()
                .filter(stored -> mayUse(stored, user))
                .map(stored -> describe(stored, all, user)).toList();
    }

    public ApplicationResponse find(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        // Who may only run the application gets no copy of its setup: it is the owner's work.
        return new ApplicationResponse(describe(stored, runsOf(user), user),
                user.manages(stored.owner()) ? stored.configuration() : null);
    }

    /** The last runs of an application tell only about runs that the person may open. */
    private List<RunRecord> runsOf(CurrentUser user) {
        return runs.findAll().stream()
                .filter(run -> user.managesRun(run.ownership().owner(), run.ownership().startedBy())).toList();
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
        ConfigurationReader.Checked checked = reader.check(configuration);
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
        if (existing.isPresent() && creator.filter(found -> found.isSharedWith(user.email())).isPresent()
                && !user.manages(creator.get().owner())) {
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
        } else if (shared) {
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
        Target target = targetForDecision(id, user);
        if (!origin.equals(target.origin())) {
            throw PortalException.conflict("TARGET_CHANGED",
                    "The address of this application was changed in the meantime. Look at the new destination first");
        }
        if (target.status() == TargetStatus.NOT_ALLOWED) {
            throw PortalException.invalid("TARGET_NOT_ALLOWED", NOT_ALLOWED);
        }
        approvals.save(new TargetApproval(stored(id, user).owner(), origin, user.email(), clock.instant()));
        return find(id, user);
    }

    /** New benchmarks at this destination are refused from now on. One that runs goes on, and cleanups stay possible. */
    public synchronized ApplicationResponse revokeTarget(String id, CurrentUser user) {
        Target target = targetForDecision(id, user);
        if (target.origin() != null) {
            approvals.delete(stored(id, user).owner(), target.origin());
        }
        return find(id, user);
    }

    private Target targetForDecision(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        if (!user.admin()) {
            throw PortalException.forbidden("Only an administrator can approve targets");
        }
        return target(stored.owner(), applicationField(reader.check(stored.configuration()).document(), "baseUrl"));
    }

    private Target target(String owner, String baseUrl) {
        Optional<TargetOrigin> origin = TargetOrigin.of(baseUrl);
        String text = origin.map(TargetOrigin::toString).orElse(null);
        if (!shared) {
            return new Target(text, TargetStatus.NOT_NEEDED, null, null);
        }
        if (origin.isEmpty()) {
            return new Target(null, TargetStatus.NO_ADDRESS, null, null);
        }
        if (!origin.get().isStandardHttps()) {
            return new Target(text, TargetStatus.NOT_ALLOWED, null, null);
        }
        return approvals.find(owner, text)
                .map(found -> new Target(text, TargetStatus.APPROVED, found.approvedBy(), found.approvedAt()))
                .orElseGet(() -> new Target(text, TargetStatus.WAITING, null, null));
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
    String managedOwner(String id, CurrentUser user) {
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
        applications.owner(id).filter(owner -> !owner.sharedWith().isEmpty())
                .ifPresent(owner -> applications.saveOwner(id, owner.with(List.of())));
    }

    /** Who may run the application besides its owner, for those who manage it. */
    public ApplicationAccess access(String id, Set<String> participants, CurrentUser user) {
        StoredApplication stored = managed(id, user);
        List<ApplicationOwner.Access> current = sharing(id);
        return new ApplicationAccess(current, participants.stream()
                .filter(email -> !email.equals(stored.owner()))
                .filter(email -> current.stream().noneMatch(access -> access.email().equals(email)))
                .sorted().toList());
    }

    /**
     * Lets a registered participant open the application and start runs of it. Changing it, its key, its access and the
     * sharing of its reports stay with the owner and the administrators. Granting twice changes nothing.
     */
    public synchronized ApplicationAccess grant(
            String id, String email, Set<String> participants, CurrentUser user) {
        StoredApplication stored = managed(id, user);
        if (!participants.contains(email) || email.equals(stored.owner())) {
            throw PortalException.invalid("NOT_A_PARTICIPANT",
                    "Only registered participants other than the owner can get access to an application");
        }
        ApplicationOwner owner = applications.owner(id).orElseThrow(() -> PortalException.notFound("This application"));
        if (!owner.isSharedWith(email)) {
            List<ApplicationOwner.Access> changed = new ArrayList<>(owner.sharedWith());
            changed.add(new ApplicationOwner.Access(email, clock.instant()));
            applications.saveOwner(id, owner.with(changed));
        }
        return access(id, participants, user);
    }

    /**
     * Ends the access of one person. New runs are refused from now on; runs that person started keep running, and that
     * person can still follow, clean up and read them.
     */
    public synchronized ApplicationAccess revoke(
            String id, String email, Set<String> participants, CurrentUser user) {
        managed(id, user);
        applications.owner(id).filter(owner -> owner.isSharedWith(email)).ifPresent(owner -> applications.saveOwner(id,
                owner.with(owner.sharedWith().stream().filter(access -> !access.email().equals(email)).toList())));
        return access(id, participants, user);
    }

    private List<ApplicationOwner.Access> sharing(String id) {
        return applications.owner(id).map(ApplicationOwner::sharedWith).orElse(List.of());
    }

    /** @param owner of the application, who will also own the run. Null when it is not known */
    public record Ready(ConfigurationReader.Loaded configuration, String owner) {
    }

    /** A configuration that can be used for a benchmark, at a destination that may be used. */
    public Ready requireReady(String id, CurrentUser user) {
        StoredApplication stored = stored(id, user);
        ConfigurationReader.Loaded loaded;
        try {
            loaded = reader.read(stored.configuration());
        } catch (InvalidConfigurationException e) {
            throw PortalException.invalidConfiguration("Correct the configuration under My App first", e.issues());
        }
        if (loaded.configuration().managementAuth().needsKey()
                && !keys.isSaved(id, loaded.configuration().application().baseUrl())) {
            throw PortalException.invalid("NO_KEY", "Enter the management key for this address under My App, step Connection, "
                    + "or choose there that Seed, Audit and Cleanup need none");
        }
        Target target = target(stored.owner(), loaded.configuration().application().baseUrl());
        switch (target.status()) {
            case NOT_NEEDED, APPROVED -> { }
            case WAITING -> throw PortalException.conflict("TARGET_NOT_APPROVED", "An administrator has to approve "
                    + target.origin() + " once before Kronos sends load to it");
            case NOT_ALLOWED, NO_ADDRESS -> throw PortalException.invalid("TARGET_NOT_ALLOWED", NOT_ALLOWED);
        }
        return new Ready(loaded, stored.owner());
    }

    /** An application that the person may use: manage it, or run it because the owner shared it. */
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

    /** Whether the person may run this application: as its owner, an administrator, or because it was shared. */
    public boolean mayUse(String id, CurrentUser user) {
        return applications.find(id).filter(stored -> mayUse(stored, user)).isPresent();
    }

    private boolean mayUse(StoredApplication stored, CurrentUser user) {
        return user.manages(stored.owner())
                || shared && applications.owner(stored.id()).filter(owner -> owner.isSharedWith(user.email())).isPresent();
    }

    private ApplicationSummary describe(StoredApplication stored, List<RunRecord> all, CurrentUser user) {
        ConfigurationReader.Checked checked = reader.check(stored.configuration());
        String baseUrl = applicationField(checked.document(), "baseUrl");
        return new ApplicationSummary(stored.id(), applicationField(checked.document(), "name"),
                baseUrl, stored.updatedAt(), stored.revision(), stored.owner(), target(stored.owner(), baseUrl),
                checked.issues().stream().noneMatch(ValidationIssue::isError),
                needsKey(checked.document()), keys.isSaved(stored.id(), baseUrl), checked.issues(),
                lastRuns(stored.id(), checked.document(), keys.savedAt(stored.id(), baseUrl), all),
                user.manages(stored.owner()), user.manages(stored.owner()) ? sharing(stored.id()) : null,
                monitored && user.manages(stored.owner()) ? monitoringStatus(stored.id(), stored.owner()) : null);
    }

    MonitoringStatus monitoringStatus(String id, String owner) {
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
    private static List<LastRun> lastRuns(
            String id, JsonNode current, Optional<Instant> keySavedAt, List<RunRecord> all) {
        Map<Preset, LastRun> last = new EnumMap<>(Preset.class);
        for (RunRecord run : all) {
            if (id.equals(run.applicationId()) && run.preset() != null && run.status() != null
                    && run.status().state() == RunStatus.State.FINISHED) {
                last.putIfAbsent(run.preset(), new LastRun(run.runId(), run.preset(), run.requestedAt(),
                        run.status().verdict(), isOutdated(run, current, keySavedAt)));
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
    static List<ValidationIssue> saveRefusals(ConfigurationReader.Checked checked) {
        if (!checked.wellFormed() && !checked.unfinished()) {
            return checked.issues().stream().filter(issue -> issue.missing() == null).toList();
        }
        return loginHeaders(checked);
    }

    private static List<ValidationIssue> loginHeaders(ConfigurationReader.Checked checked) {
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

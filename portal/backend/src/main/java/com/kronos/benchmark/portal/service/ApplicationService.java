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
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.dto.response.ApplicationResponse;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary;
import com.kronos.benchmark.portal.dto.response.ApplicationSummary.LastRun;
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.RunRecord;
import com.kronos.benchmark.portal.model.StoredApplication;
import com.kronos.benchmark.portal.repository.ApplicationRepository;
import com.kronos.benchmark.portal.repository.ManagementKeyRepository;
import com.kronos.benchmark.portal.repository.RunRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Saves and checks the configurations of applications. */
@Service
public class ApplicationService {

    private final ApplicationRepository applications;
    private final ManagementKeyRepository keys;
    private final RunRepository runs;
    private final ConfigurationReader reader = new ConfigurationReader();

    ApplicationService(ApplicationRepository applications, ManagementKeyRepository keys, RunRepository runs) {
        this.applications = applications;
        this.keys = keys;
        this.runs = runs;
    }

    public List<ApplicationSummary> findAll() {
        List<RunRecord> all = runs.findAll();
        return applications.findAll().stream().map(stored -> describe(stored, all)).toList();
    }

    public ApplicationResponse find(String id) {
        StoredApplication stored = stored(id);
        return new ApplicationResponse(describe(stored, runs.findAll()), stored.configuration());
    }

    /**
     * Saves a configuration, also an unfinished one: parts may be missing, and there may be mistakes in the meaning.
     * Nothing else in its structure may be wrong, and it may not set login headers. Unknown fields and such headers
     * could hold credentials, and those must not reach the shared volume.
     */
    public ApplicationResponse save(String id, String configuration) {
        ConfigurationReader.Checked checked = reader.check(configuration);
        List<ValidationIssue> refusals = saveRefusals(checked);
        if (!refusals.isEmpty()) {
            throw PortalException.invalidConfiguration("The configuration was not saved", refusals);
        }
        if (!applicationField(checked.document(), "id").equals(id)) {
            throw PortalException.invalid("OTHER_ID", "The configuration belongs to another application ID");
        }
        applications.save(id, configuration);
        return find(id);
    }

    public void saveKey(String id, String key) {
        if (!HeaderRules.isValidValue(key)) {
            throw PortalException.invalid("INVALID_KEY", "The key has characters that are not allowed in a header");
        }
        String baseUrl = applicationField(reader.check(stored(id).configuration()).document(), "baseUrl");
        if (baseUrl.isEmpty()) {
            throw PortalException.invalid("NO_ADDRESS", "Enter the address first. The key is kept only for this address");
        }
        keys.save(id, baseUrl, key);
    }

    /** The address in the saved configuration of today, or an empty text when it has none. */
    public String baseUrl(String id) {
        return applicationField(reader.check(stored(id).configuration()).document(), "baseUrl");
    }

    /** Removes the key first: a configuration without a key is harmless, a key without its configuration is lost. */
    public void delete(String id) {
        stored(id);
        keys.delete(id);
        applications.delete(id);
    }

    /** A configuration that can be used for a benchmark. */
    public ConfigurationReader.Loaded requireReady(String id) {
        ConfigurationReader.Loaded loaded;
        try {
            loaded = reader.read(stored(id).configuration());
        } catch (InvalidConfigurationException e) {
            throw PortalException.invalidConfiguration("Correct the configuration under My App first", e.issues());
        }
        if (loaded.configuration().managementAuth().needsKey()
                && !keys.isSaved(id, loaded.configuration().application().baseUrl())) {
            throw PortalException.invalid("NO_KEY", "Enter the management key for this address under My App, step Connection, "
                    + "or choose there that Seed, Audit and Cleanup need none");
        }
        return loaded;
    }

    private StoredApplication stored(String id) {
        return applications.find(id).orElseThrow(() -> PortalException.notFound("This application"));
    }

    private ApplicationSummary describe(StoredApplication stored, List<RunRecord> all) {
        ConfigurationReader.Checked checked = reader.check(stored.configuration());
        String baseUrl = applicationField(checked.document(), "baseUrl");
        return new ApplicationSummary(stored.id(), applicationField(checked.document(), "name"),
                baseUrl, stored.updatedAt(), checked.issues().stream().noneMatch(ValidationIssue::isError),
                needsKey(checked.document()), keys.isSaved(stored.id(), baseUrl), checked.issues(),
                lastRuns(stored.id(), checked.document(), keys.savedAt(stored.id(), baseUrl), all));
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

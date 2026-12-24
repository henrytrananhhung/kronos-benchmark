package com.kronos.benchmark.core.validator;

import com.kronos.benchmark.core.exception.TemplateException;
import com.kronos.benchmark.core.model.configuration.Correlation;
import com.kronos.benchmark.core.model.configuration.ManagementAuth;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.OutcomeRule;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.configuration.SeedConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation.Input;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.resolver.KnownVariables;
import com.kronos.benchmark.core.resolver.TemplateResolver;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;

/**
 * Checks a participant configuration: first its structure, then its meaning. Each finding says where the problem is,
 * what is wrong and how to fix it.
 */
public final class ConfigurationValidator {

    private static final Pattern PLAIN_PATH =
            Pattern.compile("(/([A-Za-z0-9._~!$&'()*+,;=:@-]|%[0-9A-Fa-f]{2})*)+");
    private static final Pattern DOT_SEGMENT = Pattern.compile("/(\\.|%2[Ee]){1,2}(/|$)");

    /**
     * All findings about a configuration.
     *
     * @param structure findings about its form. The meaning is checked only for the parts without such findings
     * @param parts     the parts whose form is right
     */
    public record Findings(List<ValidationIssue> structure, FinishedParts parts, List<ValidationIssue> meaning) {

        public List<ValidationIssue> all() {
            return Stream.concat(structure.stream(), meaning.stream()).toList();
        }
    }

    public Findings check(JsonNode document) {
        List<ValidationIssue> structure = ContractSchema.PARTICIPANT_CONFIGURATION.validate(document);
        FinishedParts parts = FinishedParts.of(document, structure);
        return new Findings(structure, parts, meaning(parts));
    }

    public List<ValidationIssue> validate(JsonNode document) {
        return check(document).all();
    }

    private static List<ValidationIssue> meaning(FinishedParts parts) {
        ParticipantConfiguration configuration = parts.configuration();
        List<ValidationIssue> issues = new ArrayList<>();
        checkManagementHeader(configuration.managementAuth(), issues);
        checkManagementPaths(configuration.managementPaths(), issues);
        checkSeedRequest(configuration, issues);
        checkSeedResponse(configuration, issues);
        for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
            if (configuration.operations().get(type) != null) {
                checkOperation(parts, type, issues);
            }
        }
        return issues;
    }

    private static void checkManagementHeader(ManagementAuth auth, List<ValidationIssue> issues) {
        if (auth != null && auth.type() == ManagementAuth.Type.API_KEY && HeaderRules.isTechnical(auth.header())) {
            issues.add(ValidationIssue.error("/managementAuth/header", "\"" + auth.header() + "\" is a protected header",
                    "Use your own header name, for example X-Api-Key"));
        }
    }

    /** The management key may be sent to these paths, so they are checked more strictly than business paths. */
    private static void checkManagementPaths(ManagementPaths paths, List<ValidationIssue> issues) {
        Map<String, String> names = new HashMap<>();
        Map<String, String> all = new LinkedHashMap<>();
        all.put("seed", paths.seed());
        all.put("audit", paths.audit());
        all.put("cleanup", paths.cleanup());
        all.forEach((name, path) -> {
            String location = "/managementPaths/" + name;
            if (path.contains("{") || path.contains("}")) {
                issues.add(ValidationIssue.error(location, "Placeholders are not possible here",
                        "Kronos sends the batch in the body, so the path is always the same"));
            } else if (!PLAIN_PATH.matcher(path).matches()) {
                issues.add(ValidationIssue.error(location, "The path has characters that are not allowed in an address",
                        "Use letters, digits and - . _ ~, and encode everything else"));
            } else if (DOT_SEGMENT.matcher(path).find()) {
                issues.add(ValidationIssue.error(location, "The path must not contain the parts \".\" or \"..\"",
                        "Write the path as the application sees it"));
            }
            String other = names.putIfAbsent(path, name);
            if (other != null) {
                issues.add(ValidationIssue.error(location, "This is also the path of " + other,
                        "Seed, audit and cleanup need three different paths"));
            }
        });
    }

    private static void checkSeedRequest(ParticipantConfiguration configuration, List<ValidationIssue> issues) {
        if (configuration.seed() == null || configuration.seed().request() == null) {
            return;
        }
        String location = "/seed/request/body";
        JsonNode body = configuration.seed().request().body();
        Set<String> used = variables(location, () -> TemplateResolver.variablesIn(body), issues);
        for (String name : used) {
            if (!KnownVariables.ofSeedRequest().contains(name)) {
                issues.add(unknownVariable(location, name, KnownVariables.ofSeedRequest()));
            }
        }
        for (String needed : List.of("batch.id", "seed.offset", "seed.count")) {
            if (!used.contains(needed)) {
                issues.add(ValidationIssue.error(location, "{{" + needed + "}} is not used",
                        "Without it, Kronos cannot ask for a certain page of a certain batch"));
            }
        }
    }

    private static void checkSeedResponse(ParticipantConfiguration configuration, List<ValidationIssue> issues) {
        if (configuration.seed() == null || configuration.seed().response() == null) {
            return;
        }
        SeedConfiguration.Response response = configuration.seed().response();
        if (configuration.needsLogin()) {
            if (response.users().headers().isEmpty()) {
                issues.add(ValidationIssue.missing("/seed/response/users", "\"headers\" is missing",
                        "/seed/response/users/headers"));
            }
            if (response.credentialsExpireAt() == null) {
                issues.add(ValidationIssue.missing("/seed/response", "\"credentialsExpireAt\" is missing",
                        "/seed/response/credentialsExpireAt"));
            }
        } else if (!response.users().headers().isEmpty()) {
            issues.add(ValidationIssue.error("/seed/response/users/headers",
                    "Your business APIs need no login, so Kronos sends no login header",
                    "Remove the login headers, or say that your test users log in"));
        }
        for (String name : response.users().headers().keySet()) {
            if (HeaderRules.isTechnical(name)) {
                issues.add(ValidationIssue.error("/seed/response/users/headers/" + name,
                        "\"" + name + "\" is a protected header", "Map only the headers that log the user in"));
            }
        }
    }

    private static void checkOperation(
            FinishedParts parts, BenchmarkOperation type, List<ValidationIssue> issues) {
        ParticipantConfiguration configuration = parts.configuration();
        Operation operation = configuration.operations().get(type);
        String location = FinishedParts.operation(type);
        Set<String> used = checkTemplates(configuration, type, operation, location, issues);
        checkHeaders(configuration, operation, location, issues);
        if (!parts.isUnfinished(location + "/outcomes") && !parts.isUnfinished(location + "/correlation")) {
            checkOutcomes(type, operation, location, issues);
        }

        if (operation.method().equals("GET") && operation.body() != null) {
            issues.add(ValidationIssue.error(
                    location + "/body", "A GET request cannot have a body", "Use \"query\" instead"));
        }
        if (type.uses(Input.SPACE) && used.stream().noneMatch(name -> name.startsWith("space."))) {
            issues.add(ValidationIssue.error(location, "The request does not say which space to reserve",
                    "Use {{space.spaceId}} in path, query or body"));
        }
        if (type.uses(Input.AMOUNT) && used.stream().noneMatch(name -> name.startsWith("deposit."))) {
            issues.add(ValidationIssue.error(location, "The request does not contain the amount",
                    "Use {{deposit.amount}}, {{deposit.amountMinor}} or {{deposit.amountText}}"));
        }
        Correlation correlation = operation.correlation();
        if (correlation != null
                && correlation.from() == Correlation.Source.REQUEST
                && !used.contains("operation.uuid")) {
            issues.add(ValidationIssue.error(location + "/correlation",
                    "The request should carry the correlation ID, but does not",
                    "Use {{operation.uuid}} in a header or the body"));
        }
    }

    private static Set<String> checkTemplates(ParticipantConfiguration configuration, BenchmarkOperation type,
            Operation operation, String location, List<ValidationIssue> issues) {
        Set<String> all = new LinkedHashSet<>();
        TemplateCheck check = (place, names) -> {
            for (String name : variables(place, names, issues)) {
                all.add(name);
                checkVariable(configuration, type, place, name, issues);
            }
        };
        check.accept(location + "/path", () -> TemplateResolver.variablesIn(operation.path()));
        operation.query().forEach((name, value) ->
                check.accept(location + "/query/" + name, () -> TemplateResolver.variablesIn(value)));
        operation.headers().forEach((name, value) ->
                check.accept(location + "/headers/" + name, () -> TemplateResolver.variablesIn(value)));
        if (operation.body() != null) {
            check.accept(location + "/body", () -> TemplateResolver.variablesIn(operation.body()));
        }
        return all;
    }

    @FunctionalInterface
    private interface TemplateCheck {
        void accept(String location, Supplier<Set<String>> variables);
    }

    private static void checkVariable(ParticipantConfiguration configuration, BenchmarkOperation type, String location,
            String name, List<ValidationIssue> issues) {
        List<String> known = KnownVariables.of(type);
        if (known.contains(name)) {
            return;
        }
        boolean userData = name.startsWith(KnownVariables.USER_DATA);
        boolean spaceData = name.startsWith(KnownVariables.SPACE_DATA) && type.uses(Input.SPACE);
        if (!userData && !spaceData) {
            issues.add(unknownVariable(location, name, known));
            return;
        }
        // With the standard seed format, the available fields are known only after seeding.
        if (configuration.seed() == null || configuration.seed().response() == null) {
            return;
        }
        Map<String, String> mapped = userData
                ? configuration.seed().response().users().data()
                : configuration.seed().response().spaces().data();
        if (!mapped.containsKey(name.split("\\.")[2])) {
            issues.add(ValidationIssue.error(location, "{{" + name + "}} is not mapped from the seed answer",
                    "Add it under /seed/response/" + (userData ? "users" : "spaces") + "/data"));
        }
    }

    private static void checkHeaders(ParticipantConfiguration configuration, Operation operation, String location,
            List<ValidationIssue> issues) {
        for (String name : operation.headers().keySet()) {
            boolean login = isLoginHeader(configuration, name);
            if (login || HeaderRules.isTechnical(name)) {
                issues.add(ValidationIssue.error(location + "/headers/" + name,
                        "\"" + name + "\" is a protected header",
                        login ? "Kronos adds login headers from the seed answer itself" : "Remove it"));
            }
        }
    }

    /** Whether a header carries the login of a user or the management key, so that its value is a secret. */
    public static boolean isLoginHeader(ParticipantConfiguration configuration, String name) {
        ManagementAuth auth = configuration.managementAuth();
        return HeaderRules.isLogin(name)
                || auth != null && auth.needsKey() && name.equalsIgnoreCase(auth.headerName())
                || isMappedLoginHeader(configuration, name);
    }

    private static boolean isMappedLoginHeader(ParticipantConfiguration configuration, String name) {
        return configuration.seed() != null
                && configuration.seed().response() != null
                && configuration.seed().response().users().headers().keySet().stream().anyMatch(name::equalsIgnoreCase);
    }

    private static void checkOutcomes(
            BenchmarkOperation type, Operation operation, String location, List<ValidationIssue> issues) {
        List<OutcomeRule> rules = operation.outcomes();
        for (int i = 0; i < rules.size(); i++) {
            checkOutcome(type, rules.get(i), location + "/outcomes/" + i, issues);
        }
        boolean pending = rules.stream().anyMatch(rule -> rule.as() == Outcome.PENDING);
        if (pending && operation.correlation() == null) {
            issues.add(ValidationIssue.error(location, "PENDING answers need \"correlation\"",
                    "Say where the request ID is, so that the audit can be matched"));
        }
        if (!pending && rules.stream().noneMatch(rule -> rule.as() == Outcome.SUCCESS)) {
            issues.add(ValidationIssue.error(location + "/outcomes", "No rule describes a successful answer",
                    "Add a rule with \"as\": \"SUCCESS\""));
        }
        if (type.equals(ParkingBenchmark.RESERVE) && !pending) {
            checkRejectionRules(rules, location, issues);
        }
    }

    private static void checkOutcome(
            BenchmarkOperation type, OutcomeRule rule, String location, List<ValidationIssue> issues) {
        if (rule.as() == Outcome.CAPACITY_ERROR) {
            return;
        }
        for (int status : rule.status()) {
            if (status == 429 || status >= 500) {
                issues.add(ValidationIssue.error(location + "/status", "Status " + status + " cannot mean " + rule.as(),
                        "429 and 5xx can only be CAPACITY_ERROR"));
            }
        }
        if (type.equals(ParkingBenchmark.READ_SPACES) && rule.as() != Outcome.SUCCESS) {
            issues.add(ValidationIssue.error(location + "/as", "Reading spaces cannot be " + rule.as(),
                    "Use SUCCESS or CAPACITY_ERROR"));
        }
    }

    private static void checkRejectionRules(List<OutcomeRule> rules, String location, List<ValidationIssue> issues) {
        if (rules.stream().noneMatch(rule -> rule.reason() == RejectionReason.SPACE_TAKEN)) {
            issues.add(ValidationIssue.error(location + "/outcomes", "No rule describes \"space taken\"",
                    "Add a REJECTED rule with reason SPACE_TAKEN"));
        }
        if (rules.stream().noneMatch(rule -> rule.reason() == RejectionReason.ALREADY_HAS_SPACE)) {
            issues.add(ValidationIssue.warning(location + "/outcomes",
                    "No rule describes \"user already has a space\"",
                    "Users reserve repeatedly under load. Without this rule, such an answer counts as a technical error"));
        }
    }

    private static Set<String> variables(
            String location, Supplier<Set<String>> names, List<ValidationIssue> issues) {
        try {
            return names.get();
        } catch (TemplateException e) {
            issues.add(ValidationIssue.error(location, e.getMessage(), null));
            return Set.of();
        }
    }

    private static ValidationIssue unknownVariable(String location, String name, List<String> known) {
        return ValidationIssue.error(location, "{{" + name + "}} is not a known variable here",
                "Available: " + String.join(", ", known.stream().sorted().toList())
                        + (known.contains("user.userId") ? ", user.data.*" : ""));
    }
}

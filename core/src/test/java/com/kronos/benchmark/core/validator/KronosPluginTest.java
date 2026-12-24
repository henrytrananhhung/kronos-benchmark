package com.kronos.benchmark.core.validator;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;

/**
 * Checks build/kronos-marketplace: the Kronos plugin for Claude Code and its marketplace, exactly as the distribution
 * repository holds them (decision 89).
 */
class KronosPluginTest {

    private static final String PLUGIN = "plugins/kronos/";
    private static final String SKILL = PLUGIN + "skills/integrate/";
    /** Texts written for the plugin, under integration-kit/ with the same path. */
    private static final Set<String> OWN_TEXTS = Set.of(".claude-plugin/plugin.json", "README.md",
            "skills/integrate/SKILL.md", "skills/integrate/CAPABILITIES.md", "skills/integrate/VALIDATION.md",
            "skills/integrate/RULES.md", "skills/check/SKILL.md", "skills/implement/SKILL.md", "skills/exit/SKILL.md",
            "hooks/hooks.json", "hooks/guard.mjs", "hooks/rules.mjs", "hooks/state.mjs", "hooks/validate.mjs",
            "hooks/validation.mjs");
    /** Files of the distribution repository's root, from integration-kit/distribution/. */
    private static final Map<String, String> DISTRIBUTION = Map.of(
            ".claude-plugin/marketplace.json", "marketplace.json",
            "README.md", "README.md",
            ".gitattributes", "gitattributes");
    private static final String MANAGEMENT_SCHEMA = SKILL + "contract/schemas/management-api.schema.json";
    private static final List<String> DOCS = List.of("integration-guide.md", "workloads.md");
    private static final List<String> SCHEMAS =
            List.of("participant-configuration.schema.json", "management-api.schema.json");
    /** The fields that Claude Code documents for plugin.json and that this plugin uses. */
    private static final Set<String> MANIFEST_FIELDS =
            Set.of("name", "version", "description", "author", "keywords", "engines", "userConfig");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)]\\(([^)\\s]+)\\)");
    private static final List<Pattern> SECRETS = List.of(
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}"),
            Pattern.compile("\\bBearer\\s+[A-Za-z0-9._~+/-]{8,}"),
            Pattern.compile("\\bAKIA[0-9A-Z]{16}\\b"),
            Pattern.compile("\\bgh[pousr]_[A-Za-z0-9]{30,}\\b"),
            Pattern.compile("\"private_key_id\"\\s*:"),
            Pattern.compile("[a-z][a-z0-9+.-]*://[^\\s/:@\"]+:[^\\s/@\"]+@", Pattern.CASE_INSENSITIVE));
    /** The invented logins of the published contract examples, the only token-like texts allowed. */
    private static final Pattern INVENTED = Pattern.compile("Bearer example-token-\\d+");

    /**
     * Claude compares an application with the guide and opens the schema only when something stays unclear, so nobody checks
     * what the guide leaves out. Each row: a message of the schema, and the texts between which the guide describes it.
     */
    private static final String REQUESTS = """
            SeedRequest      ; ## 4. Seed            ; **Response, shortened
            AuditRequest     ; ## 5. Audit           ; **`status`**
            CleanupRequest   ; ## 6. Cleanup         ; Response:
            """;
    private static final String ANSWERS = """
            SeedResponse     ; **Response, shortened ; ### More users than fit
            AuditStatus      ; **`status`**          ; ## 6. Cleanup
            AuditReservation ; | `reservations` |    ; | `charges` |
            AuditCharge      ; | `charges` |         ; | `accounts` |
            AuditAccount     ; | `accounts` |        ; | `operations` |
            AuditOperation   ; | `operations` |      ; Complete messages:
            CleanupResponse  ; Response:             ; ## 7. Describe
            """;
    /** The frame of the lists. The guide describes it without an example of its own. */
    private static final String PAGE = """
            AuditPage        ; **The lists.**        ; Complete messages:
            """;
    /** The types of JSON Schema in the words of both guides. */
    private static final Map<String, String> TYPES = Map.of("string", "text", "integer", "whole number", "number", "number",
            "boolean", "true or false", "array", "list", "object", "object", "null", "null");

    private static Path root;
    private static Map<String, byte[]> built;

    @BeforeAll
    static void readPlugin() throws IOException {
        root = Path.of(System.getProperty("kronos.root"));
        Path base = Path.of(System.getProperty("kronos.plugin"));
        built = new TreeMap<>();
        try (Stream<Path> files = Files.walk(base)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                built.put(base.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
    }

    @Test
    void holdsExactlyTheApprovedFiles() throws IOException {
        Set<String> expected = new TreeSet<>(DISTRIBUTION.keySet());
        OWN_TEXTS.forEach(name -> expected.add(PLUGIN + name));
        expected.add(PLUGIN + "release.json");
        expected.add(SKILL + "contract/README.md");
        for (String folder : List.of("openapi", "examples")) {
            filesIn(root.resolve("contract"), folder).forEach(name -> expected.add(SKILL + name));
        }
        SCHEMAS.forEach(schema -> expected.add(SKILL + "contract/schemas/" + schema));
        DOCS.forEach(doc -> expected.add(SKILL + "docs/" + doc));

        assertThat(built.keySet()).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(built.keySet()).noneMatch(name -> name.contains("run-files") || name.contains(".env")
                || name.contains("local-data") || name.endsWith(".java") || name.endsWith("result.json")
                || name.endsWith("kronos-configuration.json") || name.endsWith("kronos-findings.md")
                || name.endsWith("kronos-validation.json"));
    }

    @Test
    void copiesTheContractAndItsOwnTextsByteForByte() throws IOException {
        for (String name : built.keySet()) {
            if (name.startsWith(SKILL + "contract/")) {
                assertThat(built.get(name)).as(name)
                        .isEqualTo(Files.readAllBytes(root.resolve(name.substring(SKILL.length()))));
            }
        }
        for (String name : OWN_TEXTS) {
            assertThat(built.get(PLUGIN + name)).as(name)
                    .isEqualTo(Files.readAllBytes(root.resolve("integration-kit/" + name)));
        }
        DISTRIBUTION.forEach((name, source) -> assertThat(built.get(name)).as(name)
                .isEqualTo(readBytes(root.resolve("integration-kit/distribution/" + source))));
    }

    @Test
    void keepsEveryFileByteForByteInGit() {
        assertThat(text(".gitattributes").lines().filter(line -> !line.startsWith("#")).toList())
                .containsExactly("* -text");
    }

    @Test
    void changesTheGuidesOnlyWhereALinkLeavesThePlugin() throws IOException {
        for (String doc : DOCS) {
            String original = Files.readString(root.resolve("docs/" + doc));
            assertThat(withoutLinks(text(SKILL + "docs/" + doc))).as(doc).isEqualTo(withoutLinks(original));
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', textBlock = REQUESTS + ANSWERS + PAGE)
    void theGuideNamesEveryFieldAndAllowedValueOfAMessage(String message, String from, String to) {
        String described = described(message, from, to);

        Set<String> words = fieldsAndValues(definition(message));

        assertThat(words).as("fields of " + message + " in the schema").isNotEmpty();
        assertThat(words.stream().filter(word -> !Pattern.compile("[\"`.]" + word + "[\"`]").matcher(described).find()))
                .as("fields and values of " + message + " that the guide does not name").isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', textBlock = REQUESTS + ANSWERS)
    void theExampleOfTheGuideFollowsTheSchemaAndOtherFieldsHaveTheirTypeInWords(String message, String from, String to) {
        String described = described(message, from, to);
        JsonNode example = JsonMappers.standard().reader().without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .readTree(described.substring(described.indexOf('{')));
        JsonNode schema = json(MANAGEMENT_SCHEMA);
        String id = schema.path("$id").asString();
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemas(Map.of(id, schema.toString())));

        assertThat(registry.getSchema(SchemaLocation.of(id + "#/$defs/" + message)).validate(example)).isEmpty();
        assertThat(fields(definition(message)).keySet().stream()
                .filter(field -> example.at("/" + field.replace("[]", "/0").replace('.', '/')).isMissingNode())
                .filter(field -> typeInWords(described, field) == null))
                .as("fields of " + message + " without an example or a type in the guide").isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', textBlock = REQUESTS + ANSWERS + PAGE)
    void theTypesThatTheGuideNamesAreThoseOfTheSchema(String message, String from, String to) {
        String described = described(message, from, to);
        fields(definition(message)).forEach((field, definition) -> assertThat(typeInWords(described, field)).as(field)
                .isIn(null, type(definition)));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', textBlock = ANSWERS + PAGE)
    void theGuideMarksExactlyTheOptionalFieldsOfAnAnswer(String message, String from, String to) {
        String described = described(message, from, to);
        Set<String> marked = namesIn(described, Pattern.compile("Optional[^:|]*:([^|.]*)"));
        table(described).forEach((field, cells) -> {
            if (!cells.getOrDefault("Needed", "Required").equals("Required")) {
                marked.add(field);
            }
        });
        Map<String, JsonNode> fields = fields(definition(message));
        marked.retainAll(fields.keySet());

        assertThat(marked).isEqualTo(fields.keySet().stream().filter(field -> !isRequired(definition(message), field))
                .collect(Collectors.toCollection(TreeSet::new)));
    }

    /** A team that sends null where the schema refuses it learns so only from a failed Audit. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', textBlock = ANSWERS + PAGE)
    void theGuideAcceptsNullExactlyWhereTheSchemaDoes(String message, String from, String to) {
        String described = described(message, from, to);
        Set<String> accepted = namesIn(described, Pattern.compile("`null` for ((?:`[^`]+`(?:,|and|\\s)*)+)"));
        Map<String, JsonNode> fields = fields(definition(message));
        fields.keySet().stream().filter(field -> String.valueOf(typeInWords(described, field)).endsWith(" or null"))
                .forEach(accepted::add);
        accepted.retainAll(fields.keySet());

        assertThat(accepted).isEqualTo(fields.keySet().stream().filter(field -> type(fields.get(field)).endsWith(" or null"))
                .collect(Collectors.toCollection(TreeSet::new)));
    }

    @Test
    void theGuideSaysWhatToDoWithoutASpaceOrAnAmountAndWhatAnUnknownReasonMeans() {
        Map<String, Map<String, String>> operations =
                table(described("AuditOperation", "| `operations` |", "Complete messages:"));
        for (String field : List.of("spaceId", "amountMinor")) {
            assertThat(operations.get(field).get("Meaning")).as(field).contains("Leave it out", "`null` is refused");
        }
        assertThat(operations.get("reason").get("Meaning")).contains("counts as `OTHER`", "fails a check");
    }

    @Test
    void everyLinkLeadsToAFileOrHeadingInsideTheDistribution() {
        List<String> broken = new ArrayList<>();
        built.keySet().stream().filter(name -> name.endsWith(".md"))
                .forEach(name -> broken.addAll(brokenLinks(name, other -> built.containsKey(other) ? text(other) : null)));
        assertThat(broken).isEmpty();
    }

    @Test
    void findsALinkToAFileOutsideThePluginAndAMissingHeading() {
        String workloads = SKILL + "docs/workloads.md";
        Map<String, String> texts = Map.of(
                workloads, "See [cloud](cloud-requirements.md), [guide](integration-guide.md#1-what-it-needs), "
                        + "[here](#no-such-heading), [contract](../contract/examples) and [site](https://example.com).",
                SKILL + "docs/integration-guide.md", "# Guide\n\n## 1. What it needs\n");
        assertThat(brokenLinks(workloads, texts::get))
                .containsExactly(workloads + " -> cloud-requirements.md", workloads + " -> #no-such-heading");
    }

    @Test
    void everyExampleConfigurationPassesTheValidatorAndIsOfferedToClaude() {
        ConfigurationValidator validator = new ConfigurationValidator();
        List<String> examples = built.keySet().stream()
                .filter(name -> name.matches(Pattern.quote(SKILL) + "contract/examples/[^/]+\\.json")).toList();
        assertThat(examples).hasSizeGreaterThanOrEqualTo(8);
        for (String example : examples) {
            assertThat(validator.validate(json(example))).as(example).isEmpty();
            assertThat(text(SKILL + "SKILL.md")).as(example).contains("](" + example.substring(SKILL.length()) + ")");
        }
    }

    @Test
    void namesItsVersionTheConfigurationVersionAndItsSources() throws IOException {
        JsonNode release = json(PLUGIN + "release.json");
        JsonNode manifest = json(PLUGIN + ".claude-plugin/plugin.json");
        JsonNode schema = JsonMappers.standard().readTree(
                Files.readString(root.resolve("contract/schemas/participant-configuration.schema.json")));

        assertThat(release.path("pluginVersion").asString()).isEqualTo(manifest.path("version").asString())
                .matches("\\d+\\.\\d+\\.\\d+");
        assertThat(release.path("configurationSpecVersions")).hasSize(1);
        assertThat(release.path("configurationSpecVersions").get(0).asString())
                .isEqualTo(schema.at("/properties/specVersion/const").asString());
        assertThat(release.path("kronosSources").asString()).containsPattern("^[0-9a-f]{7,} \\d{4}-\\d{2}-\\d{2}");
        for (String name : SCHEMAS) {
            assertThat(release.at("/schemas/" + name).asString()).as(name)
                    .isEqualTo(sha256(Files.readAllBytes(root.resolve("contract/schemas/" + name))));
        }
        assertThat(release.at("/requires/claudeCode").asString())
                .isEqualTo(manifest.at("/engines/claude-code").asString()).startsWith(">=");
        assertThat(release.at("/requires/node").asString()).isEqualTo(">=24");
    }

    @Test
    void declaresOnlyDocumentedManifestFieldsAndTheTwoSettings() {
        JsonNode manifest = json(PLUGIN + ".claude-plugin/plugin.json");
        assertThat(manifest.propertyNames()).isSubsetOf(MANIFEST_FIELDS);
        assertThat(manifest.path("name").asString()).isEqualTo("kronos");
        assertThat(manifest.path("userConfig").propertyNames()).containsExactlyInAnyOrder("output_dir", "portal_url");
        assertThat(manifest.at("/userConfig/output_dir/type").asString()).isEqualTo("directory");
        assertThat(manifest.at("/userConfig/output_dir/required").asBoolean()).isTrue();
        assertThat(manifest.at("/userConfig/portal_url/type").asString()).isEqualTo("string");
        assertThat(manifest.at("/userConfig/portal_url").has("default"))
                .as("the destination is approved by the participant, never preset").isFalse();
        assertThat(manifest.toString()).doesNotContain("sensitive");
    }

    @Test
    void offersThePluginFromItsOwnFolderWithoutASecondVersion() {
        JsonNode marketplace = json(".claude-plugin/marketplace.json");
        assertThat(marketplace.path("name").asString()).isEqualTo("kronos-benchmark");
        assertThat(marketplace.path("description").asString()).isNotBlank();
        assertThat(marketplace.path("plugins")).hasSize(1);
        JsonNode entry = marketplace.path("plugins").get(0);
        assertThat(entry.path("name").asString()).isEqualTo("kronos");
        assertThat(entry.path("source").asString()).isEqualTo("./plugins/kronos");
        assertThat(entry.has("version")).as("the version lives only in plugin.json").isFalse();
    }

    @Test
    void everySkillStartsOnlyWhenTheParticipantTypesItAndUsesTheConfiguredFolder() {
        for (String skill : List.of("integrate", "check", "implement")) {
            String text = text(PLUGIN + "skills/" + skill + "/SKILL.md");
            assertThat(frontmatter(text)).as(skill).contains("disable-model-invocation: true");
            assertThat(text).as(skill).contains("${user_config.output_dir}").contains("kronos-validation.json");
        }
        assertThat(text(SKILL + "SKILL.md")).contains("## Capabilities", "Standard / Compatible / Missing / Unsupported");
        assertThat(text(SKILL + "CAPABILITIES.md"))
                .contains("**Standard**", "**Compatible**", "**Missing**", "**Unsupported**");
        // Decision 98: the team chooses the management authentication; NONE is Compatible and never blocks.
        assertThat(text(PLUGIN + "skills/implement/SKILL.md")).contains("--management-auth NONE|API_KEY|BEARER",
                "Never choose `NONE`, `API_KEY` or `BEARER` yourself", "`NONE` as **Compatible**");
        // Decision 99: the plan is approved first, a refused change is final, and /kronos:exit is the team's alone.
        assertThat(text(PLUGIN + "skills/implement/SKILL.md")).contains("`kronos-plan.json`", "A refused change is final");
        String exit = text(PLUGIN + "skills/exit/SKILL.md");
        assertThat(frontmatter(exit)).contains("disable-model-invocation: true").doesNotContain("hooks:");
    }

    /** The configuration cannot show whether Audit reports outcomes that Kronos understands, so only this reading finds it. */
    @Test
    void comparesTheValuesOfAuditAndTheOperationsOfAnAsynchronousApplication() {
        assertThat(oneLine(text(SKILL + "SKILL.md"))).contains("with its name, type, place and allowed values",
                "every value the code can write that the guide does not allow",
                "Audit then decides the outcome, so compare its section `operations` once more",
                "every `type`, `outcome` and `reason` that the code can write");
    }

    @Test
    void recommendsTheImportOnlyWhenThePluginDoes() {
        for (String skill : List.of("integrate", "check")) {
            assertThat(oneLine(text(PLUGIN + "skills/" + skill + "/SKILL.md"))).as(skill)
                    .contains("Recommend the import in the portal only when the plugin does")
                    .doesNotContain("usually the import");
        }
        for (String skill : List.of("integrate", "implement")) {
            String text = oneLine(text(PLUGIN + "skills/" + skill + "/SKILL.md"));
            assertThat(text.substring(text.indexOf("## Finish"))).as("the last words of " + skill).contains("import",
                    "While level 3 fails or a line looks like a secret, the next step is to correct the file, not to import it");
        }
        assertThat(oneLine(text(PLUGIN + "README.md"))).contains("Do not import it either: correct it first",
                "While level 3 fails or a line looks like a secret, have the file corrected first and do not import it");
    }

    @Test
    void guardsToolCallsWithHooksThatFailClosedAndLeaveOrdinaryPromptsAlone() {
        JsonNode hooks = json(PLUGIN + "hooks/hooks.json").path("hooks");
        assertThat(hooks.propertyNames()).containsExactlyInAnyOrder("UserPromptSubmit", "SessionStart", "PreToolUse",
                "PostToolUse");
        Map<String, String> modes = Map.of("UserPromptSubmit", "prompt", "SessionStart", "session", "PreToolUse", "pre");
        // Decision 90, option 3: a tool hook that cannot run refuses the call; prompts and session starts never stop.
        Map<String, String> onFailure = Map.of("UserPromptSubmit", "continue", "SessionStart", "continue", "PreToolUse", "block");
        for (String event : modes.keySet()) {
            JsonNode handler = hooks.path(event).get(0).path("hooks").get(0);
            assertThat(handler.path("command").asString()).as(event).isEqualTo("node");
            assertThat(handler.path("args").get(0).asString()).isEqualTo("${CLAUDE_PLUGIN_ROOT}/hooks/guard.mjs");
            assertThat(handler.path("args").get(1).asString()).isEqualTo(modes.get(event));
            assertThat(handler.path("onFailure").asString()).as(event).isEqualTo(onFailure.get(event));
        }
        assertThat(hooks.path("PreToolUse").get(0).path("matcher").asString()).isEqualTo("*");
        // Validation after a write, edit or read of the configuration; a failure must never stop the tool call's result.
        JsonNode validation = hooks.path("PostToolUse").get(0);
        assertThat(validation.path("matcher").asString()).isEqualTo("Read|Write|Edit");
        List<String> conditions = new ArrayList<>();
        for (JsonNode handler : validation.path("hooks")) {
            assertThat(handler.path("args").get(0).asString()).isEqualTo("${CLAUDE_PLUGIN_ROOT}/hooks/validate.mjs");
            assertThat(handler.path("onFailure").asString()).isEqualTo("continue");
            conditions.add(handler.path("if").asString());
        }
        assertThat(conditions).containsExactly("Read(//**/kronos-configuration.json)",
                "Write(//**/kronos-configuration.json)", "Edit(//**/kronos-configuration.json)");
        // The records of an implement cycle after each write or edit; a failure leaves a change counted as refused.
        assertThat(hooks.path("PostToolUse")).hasSize(2);
        JsonNode records = hooks.path("PostToolUse").get(1);
        assertThat(records.path("matcher").asString()).isEqualTo("Write|Edit");
        JsonNode post = records.path("hooks").get(0);
        assertThat(post.path("args").get(0).asString()).isEqualTo("${CLAUDE_PLUGIN_ROOT}/hooks/guard.mjs");
        assertThat(post.path("args").get(1).asString()).isEqualTo("post");
        assertThat(post.path("onFailure").asString()).isEqualTo("continue");
        for (String skill : List.of("integrate", "check", "implement")) {
            String front = frontmatter(text(PLUGIN + "skills/" + skill + "/SKILL.md"));
            assertThat(front).as(skill).contains("- matcher: \"*\"", "\"${CLAUDE_PLUGIN_ROOT}/hooks/guard.mjs\", \"workflow\"",
                    "onFailure: block");
        }
    }

    @Test
    void containsNoSecretsOnlyTheInventedLoginsOfTheContract() {
        List<String> found = new ArrayList<>();
        for (String name : built.keySet()) {
            String content = INVENTED.matcher(text(name)).replaceAll("");
            SECRETS.stream().filter(secret -> secret.matcher(content).find())
                    .forEach(secret -> found.add(name + " ~ " + secret.pattern()));
        }
        assertThat(found).isEmpty();
    }

    @Test
    void theSecretScanFindsWhatItLooksFor() {
        String planted = "url: https://user:pw@example.com and Authorization: Bearer a1b2c3d4e5f6g7h8";
        assertThat(SECRETS.stream().filter(secret -> secret.matcher(planted).find())).hasSize(2);
        assertThat(SECRETS.stream().filter(secret -> secret.matcher(
                INVENTED.matcher("Bearer example-token-1001").replaceAll("")).find())).isEmpty();
    }

    /** Links whose file is not in the distribution, or whose heading is not in that file. Web links are not followed. */
    private static List<String> brokenLinks(String file, Function<String, String> read) {
        List<String> broken = new ArrayList<>();
        Matcher matcher = LINK.matcher(read.apply(file));
        while (matcher.find()) {
            String target = matcher.group(2);
            if (target.contains("://") || target.startsWith("mailto:")) {
                continue;
            }
            int hash = target.indexOf('#');
            String path = hash < 0 ? target : target.substring(0, hash);
            String resolved = path.isEmpty() ? file : normalize(parentOf(file) + path);
            String linked = read.apply(resolved);
            boolean folder = linked == null && built.keySet().stream().anyMatch(name -> name.startsWith(resolved + "/"));
            boolean found = hash < 0 ? linked != null || folder
                    : linked != null && headings(linked).contains(target.substring(hash + 1));
            if (!found) {
                broken.add(file + " -> " + target);
            }
        }
        return broken;
    }

    /** The part of the guide that describes a message of the management schema. */
    private static String described(String message, String from, String to) {
        String guide = text(SKILL + "docs/integration-guide.md");
        int start = guide.indexOf(from, guide.indexOf(message.startsWith("Cleanup") ? "## 6. Cleanup" : "## 4. Seed"));
        assertThat(start).as(from).isNotNegative();
        int end = guide.indexOf(to, start);
        assertThat(end).as(to).isGreaterThan(start);
        return guide.substring(start, end);
    }

    /** The rows of every table with the column "Field": field, then column, then cell. */
    private static Map<String, Map<String, String>> table(String described) {
        Map<String, Map<String, String>> rows = new TreeMap<>();
        List<String> columns = List.of();
        for (String line : described.lines().toList()) {
            List<String> cells = line.startsWith("|")
                    ? Stream.of(line.substring(1).split("\\|")).map(String::strip).toList() : List.of();
            if (cells.isEmpty() || cells.getFirst().equals("Field")) {
                columns = cells;
            } else if (cells.size() == columns.size()) {
                Map<String, String> row = new TreeMap<>();
                for (int i = 1; i < cells.size(); i++) {
                    row.put(columns.get(i), cells.get(i));
                }
                namesIn(cells.getFirst(), Pattern.compile("(.*)")).forEach(field -> rows.put(field, row));
            }
        }
        return rows;
    }

    /** The type that the guide gives a field, in a table or as in "`nextCursor` (text or null)", or null. */
    private static String typeInWords(String described, String field) {
        String type = table(described).getOrDefault(field, Map.of()).get("Type");
        Matcher named = Pattern.compile("`" + Pattern.quote(field) + "` \\(([^)`]+)\\)").matcher(described);
        return type != null ? type : named.find() ? named.group(1) : null;
    }

    /** The names between backticks in the first group of every match. */
    private static Set<String> namesIn(String text, Pattern pattern) {
        Set<String> names = new TreeSet<>();
        pattern.matcher(text).results().forEach(part ->
                Pattern.compile("`([^`]+)`").matcher(part.group(1)).results().forEach(name -> names.add(name.group(1))));
        return names;
    }

    private static JsonNode definition(String message) {
        return json(MANAGEMENT_SCHEMA).at("/$defs/" + message);
    }

    private static JsonNode resolved(JsonNode definition) {
        return definition.has("$ref") ? json(MANAGEMENT_SCHEMA).at(definition.path("$ref").asString().substring(1)) : definition;
    }

    /** Every field of a message with its definition, named as in the guide, such as "users[].data.initialBalance". */
    private static Map<String, JsonNode> fields(JsonNode message) {
        Map<String, JsonNode> fields = new LinkedHashMap<>();
        message.path("properties").properties().forEach(entry -> {
            fields.put(entry.getKey(), entry.getValue());
            JsonNode items = entry.getValue().path("items");
            fields(items.isMissingNode() ? entry.getValue() : items).forEach((name, definition) ->
                    fields.put(entry.getKey() + (items.isMissingNode() ? "." : "[].") + name, definition));
        });
        return fields;
    }

    private static boolean isRequired(JsonNode message, String field) {
        int dot = field.indexOf('.');
        if (dot >= 0) {
            JsonNode part = message.path("properties").path(field.substring(0, dot).replace("[]", ""));
            return isRequired(part.has("items") ? part.path("items") : part, field.substring(dot + 1));
        }
        return message.path("required").valueStream().anyMatch(name -> name.asString().equals(field));
    }

    /** The type of a field in the words of both guides, such as "text, whole number or null". */
    private static String type(JsonNode field) {
        if (field.has("anyOf")) {
            return field.path("anyOf").valueStream().map(KronosPluginTest::type).collect(Collectors.joining(" or "));
        }
        switch (field.path("$ref").asString("")) {
            case "#/$defs/Timestamp" -> {
                return "time (ISO 8601)";
            }
            case "#/$defs/Date" -> {
                return "date (YYYY-MM-DD)";
            }
            default -> { }
        }
        JsonNode definition = resolved(field);
        if (definition.has("enum") || definition.has("const")) {
            return "text";
        }
        JsonNode type = definition.path("type");
        List<String> words = (type.isArray() ? type.valueStream() : Stream.of(type))
                .map(name -> TYPES.get(name.asString())).toList();
        String each = definition.path("additionalProperties").path("type").asString("");
        if (!each.isEmpty()) {
            return words.getFirst() + " of " + TYPES.get(each) + "s";
        }
        return words.size() == 1 ? words.getFirst()
                : String.join(", ", words.subList(0, words.size() - 1)) + " or " + words.getLast();
    }

    /** Every field of a message and every value that the schema allows, also inside its objects and lists. */
    private static Set<String> fieldsAndValues(JsonNode definition) {
        Set<String> words = new TreeSet<>(definition.path("properties").propertyNames());
        definition.path("properties").forEach(field -> words.addAll(fieldsAndValues(field)));
        definition.path("enum").forEach(value -> words.add(value.asString()));
        if (definition.has("items")) {
            words.addAll(fieldsAndValues(definition.path("items")));
        }
        return words;
    }

    /** The anchors that GitHub and most Markdown viewers give to headings. */
    private static Set<String> headings(String text) {
        Set<String> anchors = new TreeSet<>();
        text.lines().filter(line -> line.startsWith("#")).forEach(line -> anchors.add(
                line.replaceFirst("^#+\\s*", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").replace(' ', '-')));
        return anchors;
    }

    private static String frontmatter(String text) {
        assertThat(text).startsWith("---\n");
        return text.substring(4, text.indexOf("\n---\n", 4));
    }

    private static String parentOf(String file) {
        return file.contains("/") ? file.substring(0, file.lastIndexOf('/') + 1) : "";
    }

    private static String normalize(String path) {
        List<String> parts = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.equals("..") && !parts.isEmpty()) {
                parts.removeLast();
            } else if (!part.equals(".") && !part.isEmpty()) {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }

    private static String withoutLinks(String text) {
        return LINK.matcher(text).replaceAll("$1");
    }

    private static String oneLine(String text) {
        return text.replaceAll("\\s+", " ");
    }

    private static String text(String name) {
        return new String(built.get(name), StandardCharsets.UTF_8);
    }

    private static JsonNode json(String name) {
        return JsonMappers.standard().readTree(text(name));
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> filesIn(Path base, String folder) throws IOException {
        try (Stream<Path> files = Files.walk(base.resolve(folder))) {
            return files.filter(Files::isRegularFile)
                    .map(file -> "contract/" + base.relativize(file).toString().replace('\\', '/')).toList();
        }
    }
}

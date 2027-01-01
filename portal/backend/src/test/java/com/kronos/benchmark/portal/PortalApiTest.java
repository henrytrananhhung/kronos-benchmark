package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStage;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.core.validator.ContractSchema;
import jakarta.servlet.Filter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** The whole portal with real files. The worker is played by the test, which writes the same files. */
@SpringBootTest
class PortalApiTest {

    private static final String KEY = "very-secret-management-key";
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^\\]]+)]\\(([^)\\s]+)\\)");

    @TempDir
    private static Path directory;

    private final DataLayout data = new DataLayout(directory.resolve("data"));
    private MockMvcTester portal;

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) {
        registry.add("portal.data-directory", () -> directory.resolve("data").toString());
        registry.add("portal.secrets-directory", () -> directory.resolve("secrets").toString());
    }

    @BeforeEach
    void start(@Autowired WebApplicationContext context) throws IOException {
        for (String name : List.of("data", "secrets")) {
            Path folder = directory.resolve(name);
            if (Files.exists(folder)) {
                try (Stream<Path> files = Files.walk(folder)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(file);
                    }
                }
            }
        }
        Filter filter = context.getBean("localRequestFilter", Filter.class);
        Filter identity = context.getBean("identityFilter", Filter.class);
        portal = MockMvcTester.from(context, builder -> builder.addFilters(filter, identity).build());
    }

    @Test
    @DisplayName("without login, the one person on this computer is the local administrator")
    void localSession() {
        JsonNode me = get("/api/me").json();

        assertThat(me.path("email").asString()).isEqualTo("local");
        assertThat(me.path("admin").asBoolean()).isTrue();
        assertThat(me.path("mode").asString()).isEqualTo("LOCAL");
    }

    @Test
    @DisplayName("locally there are no participants to manage and no VM to stop; the audit page works")
    void localAdministration() {
        JsonNode access = get("/api/admin/access").json();
        assertThat(access.path("mode").asString()).isEqualTo("LOCAL");
        assertThat(access.path("mayChange").asBoolean()).isFalse();
        assertThat(access.path("whyNot").asString()).contains("Without Google sign-in");

        Answer change = send(HttpMethod.POST, "/api/admin/access/changes", Map.of("add", List.of("a@example.com")));
        assertThat(change.status()).isEqualTo(409);
        assertThat(change.json().path("code").asString()).isEqualTo("NOT_AVAILABLE_LOCALLY");
        Answer stop = send(HttpMethod.POST, "/api/admin/stop", null);
        assertThat(stop.status()).isEqualTo(409);
        assertThat(stop.json().path("code").asString()).isEqualTo("NOT_AVAILABLE_LOCALLY");
        assertThat(get("/api/admin/audit").status()).isEqualTo(200);
    }

    private record Answer(int status, String text) {

        JsonNode json() {
            return JsonMappers.standard().readTree(text);
        }
    }

    private Answer send(HttpMethod method, String path, Object body) {
        MockMvcTester.MockMvcRequestBuilder request = portal.method(method).uri(path);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(JsonMappers.standard().writeValueAsString(body));
        }
        return answer(request.exchange());
    }

    private static Answer answer(MvcTestResult result) {
        try {
            return new Answer(result.getResponse().getStatus(), result.getResponse().getContentAsString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Answer get(String path) {
        return send(HttpMethod.GET, path, null);
    }

    private JsonNode example(String id) {
        for (JsonNode example : get("/api/examples").json()) {
            if (example.path("id").asString().equals(id)) {
                return example;
            }
        }
        throw new IllegalArgumentException(id);
    }

    private String standard() {
        return example("standard-seed").path("configuration").asString();
    }

    private Answer save(String id, String configuration) {
        return send(HttpMethod.PUT, "/api/applications/" + id, Map.of("configuration", configuration));
    }

    /** What the preview says about the structure and about saving, which the Claude Code plugin reports. */
    private String previewSays(String configuration) {
        JsonNode preview = previewOf(configuration);
        return "wellFormed=" + preview.path("wellFormed").asBoolean() + " saveable=" + preview.path("saveable").asBoolean();
    }

    private JsonNode previewOf(String configuration) {
        return send(HttpMethod.POST, "/api/previews",
                Map.of("configuration", configuration, "sampleSeedResponse", "")).json();
    }

    private void ready() {
        assertThat(save("mock-standard", standard()).status()).isEqualTo(200);
        assertThat(send(HttpMethod.PUT, "/api/applications/mock-standard/management-key", Map.of("key", KEY)).status())
                .isEqualTo(204);
        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now(), null));
    }

    private static Map<String, Object> run(String preset) {
        return Map.of("applicationId", "mock-standard", "preset", preset);
    }

    private String start() {
        Answer answer = send(HttpMethod.POST, "/api/runs", run("trial"));
        assertThat(answer.status()).as(answer.text()).isEqualTo(202);
        return answer.json().at("/run/runId").asString();
    }

    /** What the worker does when it has finished a request. */
    private void finish(String runId) throws IOException {
        JsonNode request = JsonFiles.read(data.request(runId), JsonNode.class);
        JsonFiles.write(data.runSpec(runId), Map.of("createdAt", request.path("requestedAt"), "preset", "trial",
                "configuration", request.path("configuration"),
                "workloads", List.of(Map.of("id", "trial", "users", 50, "ratePerSecond", 20, "durationSeconds", 15))));
        JsonFiles.write(data.result(runId), Map.of("runId", runId, "verdict", "PASS"));
        JsonFiles.writeText(data.run(runId).resolve("executions/trial/records.jsonl"), "{}\n");
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.FINISHED,
                RunStage.PUBLISH, null, 1, 1, Instant.now(), Verdict.PASS, null));
        Files.delete(data.request(runId));
    }

    @Test
    @DisplayName("a configuration is stored exactly as written, with its mistakes explained")
    void saveConfiguration() throws IOException {
        String text = standard().replace("{{space.spaceId}}", "{{space.nothing}}");

        Answer saved = save("mock-standard", text);

        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.json().at("/summary/valid").asBoolean()).isFalse();
        assertThat(saved.json().at("/summary/issues/0/location").asString()).startsWith("/operations/reserve");
        assertThat(Files.readString(data.application("mock-standard"))).isEqualTo(text);
        assertThat(get("/api/applications/mock-standard").json().path("configuration").asString()).isEqualTo(text);
        assertThat(get("/api/applications").json()).hasSize(1);
    }

    @Test
    @DisplayName("unknown fields, another ID and file tricks are refused, and nothing is stored")
    void refuseConfiguration() {
        Answer secret = save("mock-standard", standard().replaceFirst("\\{", "{ \"password\": \"hunter2\","));

        assertThat(secret.status()).isEqualTo(422);
        assertThat(secret.json().at("/issues/0/message").asString()).contains("password");
        assertThat(secret.text()).doesNotContain("hunter2");
        assertThat(save("other-id", standard()).json().path("code").asString()).isEqualTo("OTHER_ID");
        assertThat(save("mock-standard", "{").status()).isEqualTo(422);
        assertThat(get("/api/applications/..%2Fkey").status()).isGreaterThanOrEqualTo(400);
        assertThat(get("/api/applications/unknown").status()).isEqualTo(404);
        assertThat(data.applications()).doesNotExist();
    }

    @Test
    @DisplayName("an unfinished configuration can be saved and continued, but cannot start a run")
    void saveDraft() throws IOException {
        String draft = """
                { "specVersion": "1", "application": { "id": "city", "name": "City", "baseUrl": "http://city:9000" },
                  "managementAuth": { "type": "BEARER" }, "money": { "currency": "USD", "decimals": 2 },
                  "seed": { "request": {}, "response": { "users": { "items": "/accounts" } } }, "operations": {} }""";

        assertThat(previewSays(draft)).isEqualTo("wellFormed=false saveable=true");
        Answer saved = save("city", draft);

        assertThat(saved.status()).as(saved.text()).isEqualTo(200);
        assertThat(saved.json().at("/summary/valid").asBoolean()).isFalse();
        assertThat(saved.json().at("/summary/issues")).extracting(issue -> issue.path("missing").asString())
                .contains("/money/unit", "/seed/request/body", "/seed/response/users/userId", "/operations/reserve");
        assertThat(Files.readString(data.application("city"))).isEqualTo(draft);
        assertThat(send(HttpMethod.PUT, "/api/applications/city/management-key", Map.of("key", KEY)).status())
                .isEqualTo(204);
        assertThat(get("/api/applications").json().at("/0/keySaved").asBoolean()).isTrue();
        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now(), null));
        Answer run = send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "city", "preset", "trial"));
        assertThat(run.json().path("code").asString()).isEqualTo("INVALID_CONFIGURATION");
        assertThat(data.requests()).doesNotExist();
    }

    /**
     * A released plugin cannot follow a renamed field, and must never take one for "no finding". It reads these names in
     * integration-kit/hooks/validation.mjs, and counts every severity but WARNING as an error (decision 91).
     */
    @Test
    @DisplayName("the preview names findings and decisions as the Claude Code plugin reads them")
    void previewAsThePluginReadsIt() {
        String warned = standard().replace("\"ALREADY_HAS_SPACE\"", "\"OTHER\"");
        JsonNode warning = previewOf(warned).path("issues");
        JsonNode wrong = previewOf(standard().replace("{{space.spaceId}}", "{{space.nothing}}"));
        JsonNode unfinished = previewOf("{ \"specVersion\": \"1\" }");

        assertThat(warned).isNotEqualTo(standard());
        assertThat(warning).hasSize(1);
        assertThat(warning.get(0).path("severity").asString()).isEqualTo("WARNING");
        assertThat(warning.get(0).path("hint").asString()).isNotBlank();
        assertThat(wrong.path("issues")).isNotEmpty().allSatisfy(issue -> {
            assertThat(issue.propertyNames()).contains("severity", "location", "message", "hint", "missing");
            assertThat(issue.path("severity").asString()).isEqualTo("ERROR");
            assertThat(issue.path("location").asString()).startsWith("/operations/reserve");
            assertThat(issue.path("message").asString()).isNotBlank();
        });
        assertThat(unfinished.path("issues")).extracting(issue -> issue.path("missing").asString())
                .contains("/managementAuth");
        for (JsonNode preview : List.of(wrong, unfinished)) {
            assertThat(preview.path("wellFormed").isBoolean()).isTrue();
            assertThat(preview.path("saveable").isBoolean()).isTrue();
        }
    }

    /** Each row adds something to an unfinished configuration that must never reach the shared volume. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "apiKey": "hunter2",                                                         | apiKey
            "application": { "id": "city", "baseUrl": "http://user:hunter2@city" },      | expected form
            "operations": { "reserve": { "headers": { "Authorization": "hunter2" } } },  | login header
            "managementAuth": { "type": "API_KEY", "header": "X-Key" }, "operations": { "spaces": { "headers": { "x-key": "hunter2" } } }, | login header
            "seed": "hunter2",                                                           | string found
            """)
    @DisplayName("an unfinished configuration with a possible secret is refused")
    void refuseSecretsInDrafts(String part, String reason) {
        String application = part.contains("\"application\"") ? "" : "\"application\": { \"id\": \"city\" },";
        String configuration = "{" + part + application + "\"specVersion\": \"1\" }";

        assertThat(previewSays(configuration)).endsWith("saveable=false");
        // A refusal always comes with an error: the plugin takes a refusal without one for no answer at all.
        assertThat(previewOf(configuration).path("issues")).extracting(issue -> issue.path("severity").asString())
                .contains("ERROR");
        Answer answer = save("city", configuration);

        assertThat(answer.status()).isEqualTo(422);
        assertThat(answer.json().path("issues").toString()).contains(reason);
        assertThat(answer.text()).doesNotContain("hunter2").doesNotContain("is missing");
        assertThat(data.applications()).doesNotExist();
    }

    @Test
    @DisplayName("a key needs an address, because it is kept only for this address")
    void keyWithoutAddress() {
        save("city", "{ \"application\": { \"id\": \"city\" } }");

        Answer answer = send(HttpMethod.PUT, "/api/applications/city/management-key", Map.of("key", KEY));

        assertThat(answer.json().path("code").asString()).isEqualTo("NO_ADDRESS");
        assertThat(directory.resolve("secrets/city.json")).doesNotExist();
    }

    private JsonNode lastRuns() {
        return get("/api/applications/mock-standard").json().at("/summary/lastRuns");
    }

    @Test
    @DisplayName("the last trial counts as outdated while the configuration differs, whatever its name is")
    void outdatedConfiguration() throws IOException {
        ready();
        assertThat(lastRuns()).isEmpty();
        String runId = start();
        assertThat(lastRuns()).isEmpty();
        finish(runId);

        assertThat(lastRuns()).hasSize(1);
        assertThat(lastRuns().at("/0/runId").asString()).isEqualTo(runId);
        assertThat(lastRuns().at("/0/verdict").asString()).isEqualTo("PASS");
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isFalse();

        save("mock-standard", standard().replace("/reservations", "/bookings"));
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isTrue();

        save("mock-standard", standard().replace("Kronos mock", "Other name"));
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isFalse();

        save("mock-standard", "{ \"application\": { \"id\": \"mock-standard\" } }");
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isTrue();
        assertThat(get("/api/runs").json()).hasSize(1);
    }

    @Test
    @DisplayName("an older trial shows the cases it tested, without literals, and is outdated until the setup is restored")
    void casesOfOlderTrial() throws IOException {
        ready();
        String older = start();
        finish(older);
        finish(start());

        assertThat(save("mock-standard", standard().replace("/reservations", "/bookings")).status()).isEqualTo(200);
        Answer cases = get("/api/runs/" + older + "/cases");

        assertThat(cases.status()).isEqualTo(200);
        assertThat(cases.json().path("outdated").asBoolean()).isTrue();
        assertThat(cases.json().at("/operations/reserve/1/as").asString()).isEqualTo("REJECTED");
        assertThat(cases.json().at("/operations/reserve/1/reason").asString()).isEqualTo("SPACE_TAKEN");
        assertThat(cases.json().at("/operations/deposit")).hasSize(2);
        assertThat(cases.text()).doesNotContain("http://", "{{", "Authorization", "baseUrl", "headers", KEY);

        save("mock-standard", standard());
        assertThat(get("/api/runs/" + older + "/cases").json().path("outdated").asBoolean()).isFalse();
        send(HttpMethod.DELETE, "/api/applications/mock-standard", null);
        assertThat(get("/api/runs/" + older + "/cases").json().path("outdated").asBoolean()).isTrue();
        assertThat(get("/api/runs/unknown/cases").status()).isEqualTo(404);
    }

    @Test
    @DisplayName("the workload settings keep official requirements, recommended settings and runner limits apart")
    void workloadSettings() {
        JsonNode settings = get("/api/workloads").json();

        assertThat(settings.at("/official/raceUsers").asInt()).isEqualTo(1_000);
        assertThat(settings.at("/official/ratePerSecond").asInt()).isEqualTo(1_500);
        assertThat(settings.at("/official/durationSeconds").asInt()).isEqualTo(180);
        assertThat(settings.at("/official/operationsPerExecution").asInt()).isEqualTo(270_000);
        assertThat(settings.at("/official/minPreAllocatedVUs").asInt()).isEqualTo(1_500);
        assertThat(settings.at("/official/minReservePercent").asInt()).isEqualTo(70);
        assertThat(settings.at("/recommended/executions").asInt()).isEqualTo(1);
        assertThat(settings.at("/recommended/preAllocatedVUs").asInt()).isEqualTo(1_500);
        assertThat(settings.at("/recommended/maxVUs").asInt()).isEqualTo(4_000);
        assertThat(settings.at("/recommended/mix/reserve").asInt()).isEqualTo(70);
        assertThat(settings.at("/limits/executions").asInt()).isEqualTo(5);
        assertThat(settings.at("/trial/users").asInt()).isEqualTo(50);
        assertThat(settings.at("/trial/scheduledOperations").asInt()).isEqualTo(300);
    }

    @Test
    @DisplayName("a workload preview gives the planned counts of the worker, and refuses what the preset does not allow")
    void workloadPreview() {
        JsonNode official = send(HttpMethod.POST, "/api/workloads/preview", Map.of("preset", "sustained", "options",
                Map.of("executions", 2, "mix", Map.of("reserve", 80, "spaces", 10, "deposit", 10)))).json();
        assertThat(official.path("category").asString()).isEqualTo("OFFICIAL");
        assertThat(official.path("executions")).hasSize(2);
        assertThat(official.at("/executions/1/id").asString()).isEqualTo("sustained-2");
        assertThat(official.at("/executions/0/preAllocatedVUs").asInt()).isEqualTo(1_500);
        assertThat(official.path("scheduledOperations").asInt()).isEqualTo(540_000);
        assertThat(official.at("/planned/reserve").asInt()).isEqualTo(432_000);

        JsonNode spacesOnly = send(HttpMethod.POST, "/api/workloads/preview", Map.of("preset", "custom", "options",
                Map.of("shape", "SUSTAINED", "ratePerSecond", 10, "durationSeconds", 5,
                        "mix", Map.of("reserve", 0, "spaces", 100, "deposit", 0)))).json();
        assertThat(spacesOnly.path("category").asString()).isEqualTo("CUSTOM");
        assertThat(spacesOnly.path("official").asBoolean()).isFalse();
        assertThat(spacesOnly.at("/planned/spaces").asInt()).isEqualTo(50);
        assertThat(spacesOnly.at("/planned/reserve").asInt()).isZero();

        JsonNode race = send(HttpMethod.POST, "/api/workloads/preview",
                Map.of("preset", "custom", "options", Map.of("shape", "RACE", "users", 100))).json();
        assertThat(race.at("/executions/0/maxVUs").asInt()).isEqualTo(100);
        assertThat(race.at("/planned/reserve").asInt()).isEqualTo(100);

        Answer tooFewReservations = send(HttpMethod.POST, "/api/workloads/preview", Map.of("preset", "sustained",
                "options", Map.of("mix", Map.of("reserve", 60, "spaces", 30, "deposit", 10))));
        assertThat(tooFewReservations.status()).isEqualTo(422);
        assertThat(tooFewReservations.json().path("code").asString()).isEqualTo("INVALID_OPTIONS");
        assertThat(send(HttpMethod.POST, "/api/workloads/preview",
                Map.of("preset", "race", "options", Map.of("users", 100))).status()).isEqualTo(422);
        assertThat(send(HttpMethod.POST, "/api/workloads/preview", Map.of("preset", "custom", "options",
                Map.of("shape", "SUSTAINED", "ratePerSecond", 1_500, "durationSeconds", 181))).json().path("message")
                .asString()).contains("270000");
    }

    private Answer previewOfMix(String mix) {
        return send(HttpMethod.POST, "/api/workloads/preview", JsonMappers.standard().readTree(
                "{\"preset\":\"custom\",\"options\":{\"shape\":\"SUSTAINED\",\"mix\":" + mix + "}}"));
    }

    @Test
    @DisplayName("a preview shows mix and counts in the order of the benchmark, whatever the order of the request")
    void orderOfMix() {
        String usual = previewOfMix("{\"reserve\":70,\"spaces\":20,\"deposit\":10}").text();

        assertThat(usual).contains("\"mix\":{\"reserve\":70,\"spaces\":20,\"deposit\":10}",
                "\"planned\":{\"reserve\":210,\"spaces\":60,\"deposit\":30}");
        assertThat(previewOfMix("{\"deposit\":10,\"spaces\":20,\"reserve\":70}").text()).isEqualTo(usual);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"reserve\":70,\"spaces\":30}", "{\"reserve\":70,\"spaces\":20,\"refund\":10}",
        "{\"reserve\":110,\"spaces\":0,\"deposit\":-10}", "{\"reserve\":70,\"spaces\":20,\"deposit\":9}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":null}", "[70,20,10]",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":10,\"refund\":0}", "{\"reserve\":70.5,\"spaces\":20,\"deposit\":10}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":\"10\"}"})
    @DisplayName("the portal refuses a mix with missing, unknown, negative, fractional or otherwise wrong shares")
    void wrongMix(String mix) {
        assertThat(previewOfMix(mix).status()).isIn(400, 422);
    }

    @Test
    @DisplayName("an unknown or missing operation is named in the answer")
    void unknownOperation() {
        assertThat(previewOfMix("{\"reserve\":70,\"spaces\":20,\"deposit\":10,\"refund\":0}").json().path("message")
                .asString()).isEqualTo(
                        "This benchmark has no operation \"refund\". Its operations are reserve, spaces, deposit");
        assertThat(previewOfMix("{\"reserve\":70,\"spaces\":30}").json().path("message").asString())
                .isEqualTo("The share of deposit is missing. Use 0 to leave it out");
    }

    @Test
    @DisplayName("a custom benchmark is never official, and the history shows its category, shape and size")
    void customRun() throws IOException {
        ready();
        Answer answer = send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset",
                "custom", "options", Map.of("shape", "SUSTAINED", "mix",
                        Map.of("reserve", 70, "spaces", 20, "deposit", 10), "ratePerSecond", 1_500,
                        "durationSeconds", 180)));

        assertThat(answer.status()).as(answer.text()).isEqualTo(202);
        assertThat(answer.json().at("/run/category").asString()).isEqualTo("CUSTOM");
        assertThat(answer.json().at("/run/official").asBoolean()).isFalse();
        assertThat(answer.json().at("/run/shape").isNull()).as("not planned yet").isTrue();
        String runId = answer.json().at("/run/runId").asString();
        finish(runId);
        assertThat(get("/api/runs").json().get(0).path("size").asString())
                .isEqualTo("50 users, 20 per second for 15 s, mix 70/20/10");

        for (String shape : List.of("RACE", "SUSTAINED")) {
            JsonFiles.write(data.runSpec(runId), Map.of("createdAt", "2026-12-19T09:59:00Z", "preset", "custom",
                    "configuration", JsonMappers.standard().readTree(standard()),
                    "workloads", List.of(Map.of("id", "custom-1", "type", shape, "users", 100))));
            assertThat(get("/api/runs").json().get(0).path("shape").asString()).isEqualTo(shape);
        }
    }

    @Test
    @DisplayName("the last trial counts as outdated after a change of the key, and not when the same key is entered")
    void outdatedKey() throws IOException {
        ready();
        finish(start());
        String path = "/api/applications/mock-standard/management-key";

        send(HttpMethod.PUT, path, Map.of("key", KEY));
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isFalse();

        send(HttpMethod.PUT, path, Map.of("key", "another-key"));
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isTrue();
        assertThat(lastRuns().toString()).doesNotContain("another-key");
    }

    private String keyOfStandard() {
        Path file = directory.resolve("secrets/mock-standard.json");
        return Files.exists(file) ? JsonFiles.read(file, StoredKey.class).key() : null;
    }

    private String open() {
        return standard().replace("{ \"type\": \"BEARER\" }", "{ \"type\": \"NONE\" }");
    }

    @Test
    @DisplayName("without management authentication, a run needs no key and later keys do not matter")
    void noManagementKey() throws IOException {
        assertThat(save("mock-standard", standard()).json().at("/summary/keyNeeded").asBoolean()).isTrue();
        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now(), null));
        assertThat(send(HttpMethod.POST, "/api/runs", run("trial")).json().path("code").asString())
                .isEqualTo("NO_KEY");

        JsonNode summary = save("mock-standard", open()).json().path("summary");
        assertThat(summary.path("keyNeeded").asBoolean()).isFalse();
        assertThat(summary.path("keySaved").asBoolean()).isFalse();
        assertThat(summary.path("valid").asBoolean()).isTrue();

        finish(start());
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isFalse();
        send(HttpMethod.PUT, "/api/applications/mock-standard/management-key", Map.of("key", KEY));
        assertThat(lastRuns().at("/0/outdated").asBoolean()).as("a key that is not sent").isFalse();
    }

    @Test
    @DisplayName("changing to no management authentication keeps the saved key, and changing back uses it again")
    void keyIsKept() throws IOException {
        ready();
        finish(start());

        assertThat(save("mock-standard", open()).json().at("/summary/keySaved").asBoolean()).isTrue();
        assertThat(keyOfStandard()).isEqualTo(KEY);
        assertThat(lastRuns().at("/0/outdated").asBoolean()).as("tested with a key").isTrue();

        JsonNode back = save("mock-standard", standard()).json().path("summary");
        assertThat(back.path("keyNeeded").asBoolean()).isTrue();
        assertThat(back.path("keySaved").asBoolean()).isTrue();
        assertThat(lastRuns().at("/0/outdated").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("on one computer there is no monitoring, and a run leaves nothing of it behind")
    void noMonitoring() throws IOException {
        ready();
        String runId = start();
        finish(runId);

        assertThat(get("/api/applications").json().at("/0/monitoring").isNull()).isTrue();
        assertThat(get("/api/applications/mock-standard/monitoring").status()).isEqualTo(404);
        JsonNode infrastructure = get("/api/runs/" + runId + "/infrastructure").json();
        assertThat(infrastructure.path("status").asString()).isEqualTo("OFF");
        assertThat(infrastructure.path("collectable").asBoolean()).isFalse();
        assertThat(directory.resolve("data/monitoring")).doesNotExist();
    }

    @Test
    @DisplayName("on one computer an official run needs no infrastructure evidence, and its record is complete")
    void officialRunWithoutMonitoring() throws IOException {
        ready();
        Answer answer = send(HttpMethod.POST, "/api/runs", run("race"));
        assertThat(answer.status()).as(answer.text()).isEqualTo(202);
        String runId = answer.json().at("/run/runId").asString();
        assertThat(JsonFiles.read(data.request(runId), JsonNode.class).has("evidence"))
                .as("the request stays readable for the worker of the release before").isFalse();
        assertThat(JsonFiles.read(data.runOwnership(runId), JsonNode.class).at("/evidence/basis").asString())
                .isEqualTo("MONITORING_OFF");
        assertThat(get("/api/runs/" + runId + "/infrastructure").json().path("official").isNull())
                .as("nothing is decided while the run waits").isTrue();

        JsonNode request = JsonFiles.read(data.request(runId), JsonNode.class);
        JsonFiles.write(data.runSpec(runId), Map.of("createdAt", request.path("requestedAt"), "preset", "race",
                "configuration", request.path("configuration"),
                "workloads", List.of(Map.of("id", "race", "type", "RACE", "users", 1000))));
        JsonFiles.writeText(data.result(runId), """
                { "runId": "%s", "verdict": "FAIL", "executions": [ { "workload": { "id": "race" },
                  "timing": { "loadStartedAt": "2026-12-20T10:00:00Z", "measuredFrom": "2026-12-20T10:00:00Z",
                    "measuredTo": "2026-12-20T10:00:04Z", "loadEndedAt": "2026-12-20T10:00:04Z" } } ] }
                """.formatted(runId));
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.FINISHED,
                RunStage.PUBLISH, null, 1, 1, Instant.now(), Verdict.FAIL, null));
        Files.delete(data.request(runId));

        JsonNode official = get("/api/runs/" + runId + "/infrastructure").json().path("official");
        assertThat(official.path("record").asString()).isEqualTo("COMPLETE");
        assertThat(official.path("evidence").asString()).isEqualTo("NOT_REQUIRED");
        assertThat(get("/api/runs/" + runId).json().at("/run/verdict").asString()).as("the verdict is unchanged")
                .isEqualTo("FAIL");
        assertThat(directory.resolve("data/monitoring")).doesNotExist();
    }

    @Test
    @DisplayName("a run from before decision 108 keeps its verdict, and its official record is not assessed")
    void historicalRun() throws IOException {
        ready();
        String runId = start();
        finish(runId);
        JsonFiles.write(data.runSpec(runId), Map.of("createdAt", "2026-11-01T10:00:00Z", "preset", "sustained",
                "workloads", List.of()));
        JsonFiles.writeText(data.runOwnership(runId), "{\"owner\":\"local\",\"startedBy\":\"local\","
                + "\"startedAt\":\"2026-11-01T10:00:00Z\",\"visibility\":\"PRIVATE\"}");

        JsonNode official = get("/api/runs/" + runId + "/infrastructure").json().path("official");
        assertThat(official.path("record").asString()).isEqualTo("NOT_ASSESSED");
        assertThat(get("/api/runs/" + runId).json().at("/run/verdict").asString()).isEqualTo("PASS");
    }

    private Answer delete() {
        return send(HttpMethod.DELETE, "/api/applications/mock-standard", null);
    }

    @Test
    @DisplayName("deleting an application removes its key and keeps its reports")
    void deleteApplication() throws IOException {
        ready();
        String runId = start();
        finish(runId);

        assertThat(delete().status()).isEqualTo(204);

        assertThat(data.application("mock-standard")).doesNotExist();
        assertThat(directory.resolve("secrets/mock-standard.json")).doesNotExist();
        assertThat(get("/api/applications").json()).isEmpty();
        assertThat(get("/api/runs").json()).hasSize(1);
        assertThat(get("/api/runs/" + runId + "/result").status()).isEqualTo(200);
        assertThat(delete().status()).isEqualTo(404);
    }

    @Test
    @DisplayName("an application is not deleted while a run waits, runs, has died or has left test data")
    void refuseDeletion() throws IOException {
        ready();
        String runId = start();
        assertThat(delete().json().path("code").asString()).as("waiting").isEqualTo("IN_USE");

        JsonFiles.write(data.activeRun(), Map.of("runId", runId));
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.RUNNING,
                RunStage.EXECUTE, "trial", 1, 1, Instant.now(), null, null));
        assertThat(delete().json().path("code").asString()).as("running").isEqualTo("IN_USE");

        finish(runId);
        assertThat(delete().json().path("code").asString()).as("still announced").isEqualTo("IN_USE");

        Files.delete(data.activeRun());
        JsonFiles.write(data.openBatches().resolve("a.json"),
                Map.of("runId", runId, "applicationId", "mock-standard"));
        assertThat(delete().json().path("code").asString()).as("test data").isEqualTo("TEST_DATA_LEFT");
        assertThat(data.application("mock-standard")).exists();
        assertThat(directory.resolve("secrets/mock-standard.json")).exists();

        JsonFiles.write(data.openBatches().resolve("a.json"),
                Map.of("runId", runId, "applicationId", "another"));
        assertThat(delete().status()).isEqualTo(204);
    }

    @Test
    @DisplayName("no answer contains the management key, and it counts only for its address")
    void managementKey() {
        ready();

        String path = "/api/applications/mock-standard/management-key";
        List<String> answers = List.of(get("/api/applications").text(),
                get("/api/applications/mock-standard").text(), get("/api/worker").text(),
                send(HttpMethod.PUT, path, Map.of("key", KEY + "\n")).text(),
                answer(portal.put().uri(path).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"" + KEY + "\",").exchange()).text());
        assertThat(answers).noneMatch(text -> text.contains(KEY));
        assertThat(JsonFiles.read(directory.resolve("secrets/mock-standard.json"), StoredKey.class).key())
                .isEqualTo(KEY);
        assertThat(get("/api/applications").json().at("/0/keySaved").asBoolean()).isTrue();

        save("mock-standard", standard().replace("http://mock:8080", "http://somewhere-else:8080"));

        assertThat(get("/api/applications").json().at("/0/keySaved").asBoolean()).isFalse();
        assertThat(send(HttpMethod.POST, "/api/runs", run("trial")).json().path("code").asString())
                .isEqualTo("NO_KEY");
    }

    @Test
    @DisplayName("a run request has the form that the worker expects, and no key")
    void startRun() throws IOException {
        ready();

        String runId = start();

        JsonNode request = JsonFiles.read(data.request(runId), JsonNode.class);
        assertThat(ContractSchema.RUN_REQUEST.validate(request)).isEmpty();
        assertThat(JsonFiles.read(data.request(runId), RunRequest.class).configuration())
                .isEqualTo(JsonFiles.read(data.application("mock-standard"), JsonNode.class));
        assertThat(Files.readString(data.request(runId))).doesNotContain(KEY);
        assertThat(get("/api/runs/" + runId).json().at("/run/state").asString()).isEqualTo("QUEUED");
        // A trial is never official. Its size is known only once the worker has planned it.
        assertThat(get("/api/runs/" + runId).json().at("/run/official").asBoolean()).isFalse();
        assertThat(get("/api/runs/" + runId).json().at("/run/size").isNull()).isTrue();
        assertThat(send(HttpMethod.POST, "/api/runs", run("trial")).json().path("code").asString()).isEqualTo("BUSY");
    }

    @Test
    @DisplayName("an official preset is marked as official in the history")
    void officialRun() {
        ready();

        Answer answer = send(HttpMethod.POST, "/api/runs", run("race"));

        assertThat(answer.status()).as(answer.text()).isEqualTo(202);
        assertThat(answer.json().at("/run/official").asBoolean()).isTrue();
        assertThat(get("/api/runs").json().get(0).path("official").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("a run is refused without a worker, with wrong options or with a wrong currency for official presets")
    void refuseRun() {
        ready();
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "race",
                "options", Map.of("users", 5))).json().path("code").asString()).isEqualTo("INVALID_OPTIONS");
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "trial",
                "options", Map.of("users", 10))).json().path("code").asString()).isEqualTo("INVALID_OPTIONS");
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "custom",
                "options", Map.of("shape", "SUSTAINED", "users", 0))).json().path("code").asString())
                .isEqualTo("INVALID_OPTIONS");
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "sustained",
                "options", Map.of("mix", Map.of("reserve", 60, "spaces", 30, "deposit", 10)))).json().path("message")
                .asString()).contains("70");
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "trial",
                "options", Map.of("openingBalance", 0))).status()).isEqualTo(400);
        assertThat(send(HttpMethod.POST, "/api/runs", run("everything")).status()).isEqualTo(400);

        save("mock-standard", standard().replace("USD", "EUR"));
        assertThat(send(HttpMethod.POST, "/api/runs", run("race")).json().at("/issues/0/location").asString())
                .isEqualTo("/money/currency");

        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now().minusSeconds(60), null));
        assertThat(send(HttpMethod.POST, "/api/runs", run("trial")).json().path("code").asString())
                .isEqualTo("NO_WORKER");
        assertThat(get("/api/worker").json().path("available").asBoolean()).isFalse();
        assertThat(get("/api/runs").json()).isEmpty();
    }

    @Test
    @DisplayName("a run goes from queued over running to finished, and can be cancelled only before the end")
    void progress() throws IOException {
        ready();
        String runId = start();
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.RUNNING,
                RunStage.EXECUTE, "trial", 1, 1, Instant.now(), null, null));

        JsonNode running = get("/api/runs/" + runId).json();
        assertThat(running.at("/run/state").asString()).isEqualTo("RUNNING");
        assertThat(running.path("stage").asString()).isEqualTo("EXECUTE");
        assertThat(running.path("cancellable").asBoolean()).isTrue();
        assertThat(get("/api/runs/" + runId + "/result").status()).isEqualTo(404);
        assertThat(get("/api/runs/" + runId + "/evidence").status()).isEqualTo(404);

        Answer cancelled = send(HttpMethod.POST, "/api/runs/" + runId + "/cancel", null);
        assertThat(cancelled.json().path("cancelRequested").asBoolean()).isTrue();
        assertThat(data.cancelRequest(runId)).exists();

        finish(runId);
        JsonNode finished = get("/api/runs").json().get(0);
        assertThat(finished.path("state").asString()).isEqualTo("FINISHED");
        assertThat(finished.path("verdict").asString()).isEqualTo("PASS");
        assertThat(finished.path("applicationName").asString()).contains("Kronos mock");
        assertThat(finished.path("official").asBoolean()).isFalse();
        assertThat(finished.path("size").asString()).isEqualTo("50 users, 20 per second for 15 s, mix 70/20/10");
        assertThat(finished.path("shape").isNull()).as("only a custom benchmark has a shape").isTrue();
        assertThat(send(HttpMethod.POST, "/api/runs/" + runId + "/cancel", null).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("result and evidence are the files of the worker, unchanged")
    void downloads() throws IOException {
        ready();
        String runId = start();
        finish(runId);

        assertThat(get("/api/runs/" + runId + "/result").text()).isEqualTo(Files.readString(data.result(runId)));
        MvcTestResult evidence = portal.get().uri("/api/runs/" + runId + "/evidence").exchange();
        List<String> names = new ArrayList<>();
        try (ZipInputStream zip =
                new ZipInputStream(new ByteArrayInputStream(evidence.getResponse().getContentAsByteArray()))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                names.add(entry.getName());
            }
        }
        assertThat(names).containsExactlyInAnyOrder(
                "executions/trial/records.jsonl", "result.json", "run-spec.json", "status.json");
        assertThat(data.root().resolve("evidence")).as("nothing of Cloud Storage (decision 120)").doesNotExist();
        assertThat(get("/api/runs/..%2F..%2Fsecrets/result").status()).isGreaterThanOrEqualTo(400);
        assertThat(get("/api/runs/20260101-000000-aaaaaa/result").status()).isEqualTo(404);
    }

    @Test
    @DisplayName("applications with test data of a dead run are reported, the active run is not")
    void blockedApplications() {
        JsonFiles.write(data.activeRun(), Map.of("runId", "20261216-100000-aaaaaa"));
        JsonFiles.write(data.openBatches().resolve("a.json"),
                Map.of("runId", "20261216-100000-aaaaaa", "applicationId", "running"));
        JsonFiles.write(data.openBatches().resolve("b.json"),
                Map.of("runId", "20261215-100000-bbbbbb", "applicationId", "left-behind"));

        JsonNode worker = get("/api/worker").json();

        assertThat(worker.path("activeRunId").asString()).isEqualTo("20261216-100000-aaaaaa");
        assertThat(worker.path("blockedApplications").toString()).isEqualTo("[\"left-behind\"]");
    }

    private String address() {
        return JsonMappers.standard().readTree(standard()).at("/application/baseUrl").asString();
    }

    /** What the worker writes when it keeps the test data of a run, or when a cleanup failed. */
    private void marker(String runId, String batchId, String applicationId, String baseUrl, boolean kept,
            String problem) {
        Map<String, Object> marker = new HashMap<>(Map.of("batchId", batchId, "runId", runId,
                "applicationId", applicationId, "retained", kept,
                "configuration", Map.of("application", Map.of("id", applicationId, "baseUrl", baseUrl))));
        if (problem != null) {
            marker.put("problem", problem);
            marker.put("problemAt", "2026-12-19T10:00:00Z");
        }
        JsonFiles.write(data.openBatches().resolve(batchId + ".json"), marker);
    }

    private Answer startWith(List<String> cleanUpFirst) {
        return send(HttpMethod.POST, "/api/runs",
                Map.of("applicationId", "mock-standard", "preset", "trial", "cleanUpFirst", cleanUpFirst));
    }

    @Test
    @DisplayName("kept test data at the same target needs consent before a new run, by application ID or by address")
    void keptDataBlocksTheTarget() throws IOException {
        ready();
        String earlier = start();
        finish(earlier);
        marker(earlier, earlier + "-trial", "mock-standard", address(), true, null);
        marker("20261201-100000-cccccc", "copy-batch", "copy-of-standard", address(), true, null);
        marker("20261201-100000-dddddd", "elsewhere-batch", "independent", "http://elsewhere:8080", true, null);

        assertThat(get("/api/runs").json().get(0).path("cleanup").asString()).isEqualTo("KEPT");
        JsonNode inTheWay = get("/api/runs/in-the-way?applicationId=mock-standard").json();
        assertThat(inTheWay).extracting(entry -> entry.path("runId").asString())
                .containsExactlyInAnyOrder(earlier, "20261201-100000-cccccc");
        assertThat(inTheWay.get(0).path("baseUrl").asString()).isEqualTo(address());

        Answer refused = startWith(List.of(earlier + "-trial"));
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.json().path("code").asString()).isEqualTo("PENDING_CLEANUP");
        assertThat(refused.json().path("message").asString()).contains("copy-batch").doesNotContain(earlier + "-trial");
        assertThat(data.requests()).isEmptyDirectory();

        Answer started = startWith(List.of(earlier + "-trial", "copy-batch"));
        assertThat(started.status()).as(started.text()).isEqualTo(202);
        String runId = started.json().at("/run/runId").asString();
        JsonNode request = JsonFiles.read(data.request(runId), JsonNode.class);
        assertThat(request.path("cleanUpFirst").toString()).isEqualTo("[\"" + earlier + "-trial\",\"copy-batch\"]");
        assertThat(ContractSchema.RUN_REQUEST.validate(request)).isEmpty();
    }

    @Test
    @DisplayName("a cleanup is asked for once, shows its state, and can be tried again after a failure")
    void cleanupRequest() throws IOException {
        ready();
        String runId = start();
        finish(runId);
        assertThat(get("/api/runs").json().get(0).path("cleanup").asString()).isEqualTo("CLEAN");
        assertThat(send(HttpMethod.POST, "/api/runs/" + runId + "/cleanup", null).status()).isEqualTo(409);

        marker(runId, runId + "-trial", "mock-standard", address(), true, null);
        Answer first = send(HttpMethod.POST, "/api/runs/" + runId + "/cleanup", null);
        Answer second = send(HttpMethod.POST, "/api/runs/" + runId + "/cleanup", null);
        assertThat(first.status()).isEqualTo(202);
        assertThat(second.status()).isEqualTo(202);
        assertThat(second.json().at("/pendingCleanup/state").asString()).isEqualTo("CLEANING");
        try (Stream<Path> requests = Files.list(data.requests())) {
            assertThat(requests.map(Path::getFileName).map(Path::toString)).containsExactly(runId + ".cleanup");
        }

        // The worker could not remove it: the marker stays with the reason, and the request is done.
        Files.delete(data.cleanupRequest(runId));
        marker(runId, runId + "-trial", "mock-standard", address(), true, "The application did not answer");
        JsonNode failed = get("/api/runs/" + runId).json();
        assertThat(failed.at("/run/cleanup").asString()).isEqualTo("FAILED");
        assertThat(failed.at("/pendingCleanup/problem").asString()).isEqualTo("The application did not answer");
        assertThat(failed.at("/pendingCleanup/batchIds/0").asString()).isEqualTo(runId + "-trial");
        assertThat(get("/api/worker").json().at("/pendingCleanups/0/state").asString()).isEqualTo("FAILED");
        assertThat(send(HttpMethod.POST, "/api/runs/" + runId + "/cleanup", null).status()).isEqualTo(202);

        Files.delete(data.openBatches().resolve(runId + "-trial.json"));
        Files.delete(data.cleanupRequest(runId));
        assertThat(get("/api/runs/" + runId).json().at("/run/cleanup").asString()).isEqualTo("CLEAN");
    }

    @Test
    @DisplayName("during an update no run and no cleanup starts, while a cancel still works; afterwards both work")
    void pausedForAnUpdate() throws IOException {
        ready();
        String runId = start();
        finish(runId);
        marker(runId, runId + "-trial", "mock-standard", address(), true, null);
        Files.writeString(data.maintenance(), "{}");

        Answer run = startWith(List.of(runId + "-trial"));
        Answer cleanup = send(HttpMethod.POST, "/api/runs/" + runId + "/cleanup", null);
        assertThat(run.status()).isEqualTo(503);
        assertThat(run.json().path("code").asString()).isEqualTo("MAINTENANCE");
        assertThat(cleanup.status()).isEqualTo(503);
        assertThat(cleanup.json().path("code").asString()).isEqualTo("MAINTENANCE");
        try (Stream<Path> requests = Files.list(data.requests())) {
            assertThat(requests).isEmpty();
        }

        Files.delete(data.maintenance());
        assertThat(send(HttpMethod.POST, "/api/runs/" + runId + "/cleanup", null).status()).isEqualTo(202);
    }

    @Test
    @DisplayName("the key that kept test data at an earlier address needs cannot be replaced before its cleanup")
    void keyOfKeptData() {
        ready();
        marker("20261201-100000-cccccc", "old-batch", "mock-standard", "http://old-address:8080", true, null);

        Answer refused = send(HttpMethod.PUT, "/api/applications/mock-standard/management-key", Map.of("key", "other"));
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.json().path("message").asString()).contains("http://old-address:8080");

        marker("20261201-100000-cccccc", "old-batch", "mock-standard", address(), true, null);
        assertThat(send(HttpMethod.PUT, "/api/applications/mock-standard/management-key", Map.of("key", "other"))
                .status()).isEqualTo(204);
    }

    @Test
    @DisplayName("the progress shows the planned load time and whether the worker is alive, without estimating more")
    void timing() {
        ready();
        String runId = start();
        assertThat(get("/api/runs/" + runId).json().path("liveness").asString()).isEqualTo("WAITING");

        Instant loadStarted = Instant.parse("2026-12-19T10:00:00Z");
        JsonFiles.write(data.runSpec(runId), Map.of("createdAt", "2026-12-19T09:59:00Z", "preset", "trial",
                "configuration", JsonMappers.standard().readTree(standard()),
                "limits", Map.of("settlementTimeoutSeconds", 120),
                "workloads", List.of(Map.of("id", "trial", "type", "SUSTAINED", "users", 50, "ratePerSecond", 20,
                        "durationSeconds", 15, "warmUpSeconds", 2))));
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.RUNNING,
                RunStage.EXECUTE, "trial", 1, 1, loadStarted, null, null));

        JsonNode running = get("/api/runs/" + runId).json();
        assertThat(running.path("liveness").asString()).isEqualTo("RUNNING");
        assertThat(running.path("plannedLoadSeconds").asInt()).isEqualTo(17);
        assertThat(running.path("plannedLoadTotal").asInt()).isEqualTo(17);
        assertThat(running.path("plannedLoadEndAt").asString()).isEqualTo("2026-12-19T10:00:17Z");
        assertThat(running.path("settlementSeconds").asInt()).isEqualTo(120);
        assertThat(running.at("/run/baseUrl").asString()).isEqualTo(address());
        assertThat(running.at("/run/cleanup").isNull()).isTrue();

        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.RUNNING,
                RunStage.AUDIT, "trial", 1, 1, loadStarted, null, null));
        assertThat(get("/api/runs/" + runId).json().path("plannedLoadEndAt").isNull()).isTrue();

        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now().minusSeconds(60), runId));
        JsonNode silent = get("/api/runs/" + runId).json();
        assertThat(silent.path("liveness").asString()).isEqualTo("DISCONNECTED");
        assertThat(silent.path("workerSeenAt").isNull()).isFalse();
    }

    @Test
    @DisplayName("the integration examples follow the contract, so participants can copy them")
    void integrationExamples() {
        JsonNode examples = get("/api/integration-examples").json();

        assertThat(examples).extracting(example -> String.join(" ", example.path("call").asString(),
                example.path("section").asString("-"), example.path("variant").asString("-"))).containsExactly(
                "seed - -", "seed - no-login", "audit status -", "audit reservations -", "audit charges -",
                "audit accounts -", "audit operations -", "audit status after-cleanup",
                "audit operations asynchronous", "cleanup - -", "cleanup - in-progress");
        for (JsonNode example : examples) {
            JsonNode request = JsonMappers.standard().readTree(example.path("request").asString());
            JsonNode answer = JsonMappers.standard().readTree(example.path("answer").asString());
            ContractSchema schema = switch (example.path("call").asString()) {
                case "seed" -> ContractSchema.SEED_RESPONSE;
                case "cleanup" -> ContractSchema.CLEANUP_RESPONSE;
                default -> example.path("section").asString().equals("status")
                        ? ContractSchema.AUDIT_STATUS : ContractSchema.AUDIT_PAGE;
            };
            assertThat(schema.validate(answer)).isEmpty();
            assertThat(answer.path("batchId")).isEqualTo(request.path("batchId"));
            assertThat(answer.path("section")).isEqualTo(request.path("section"));
            if (example.path("call").asString().equals("seed")) {
                JsonNode complete = JsonMappers.standard().readTree(example.path("completeAnswer").asString());
                assertThat(schema.validate(complete)).isEmpty();
                assertThat(complete.path("users").size()).isEqualTo(request.path("count").asInt());
                assertThat(complete.path("spaces").size()).isEqualTo(request.path("requiredSpaces").asInt());
                assertThat(complete.path("users").get(0)).isEqualTo(answer.path("users").get(0));
            }
        }
    }

    @Test
    @DisplayName("the contract can be downloaded with every published file, in its own folders")
    void contractArchive() throws IOException {
        Map<String, String> files = download("/api/contract");

        assertThat(files.values()).noneMatch(String::isEmpty);
        assertThat(files.keySet()).containsExactlyInAnyOrderElementsOf(publishedContract());
    }

    @Test
    @DisplayName("the documentation is the guides and the contract of this version, and nothing else")
    void documentationArchive() throws IOException {
        Map<String, String> files = download("/api/documentation");

        List<String> expected = new ArrayList<>(List.of("README.md", "docs/integration-guide.md", "docs/workloads.md",
                "docs/troubleshooting.md"));
        publishedContract().forEach(name -> expected.add("contract/" + name));
        assertThat(files.keySet()).containsExactlyInAnyOrderElementsOf(expected);

        Path repository = Path.of("../..");
        for (String name : publishedContract()) {
            assertThat(files.get("contract/" + name)).as(name)
                    .isEqualTo(Files.readString(repository.resolve("contract/" + name)));
        }
        for (String guide : List.of("docs/integration-guide.md", "docs/workloads.md")) {
            assertThat(withoutLinks(files.get(guide))).as(guide)
                    .isEqualTo(withoutLinks(Files.readString(repository.resolve(guide))));
        }
        assertThat(files.get("README.md")).doesNotContain("{{")
                .contains("benchmark definition version " + ParkingBenchmark.DEFINITION.version());
    }

    @Test
    @DisplayName("the troubleshooting in the documentation has every text that the guide in the portal shows")
    void troubleshooting() throws IOException {
        String guide = download("/api/documentation").get("docs/troubleshooting.md");
        JsonNode source = JsonMappers.standard().readTree(Files.readString(Path.of(
                "../frontend/src/app/features/application/utils/troubleshooting.json")));

        for (String part : List.of("places", "statuses", "groups")) {
            assertThat(source.path(part).size()).as(part).isPositive();
        }
        source.path("places").forEach(place -> assertThat(guide).contains("| " + place.path("what").asString() + " | "
                + place.path("kronos").asString() + " | " + place.path("logs").asString() + " |\n"));
        source.path("statuses").forEach(status -> assertThat(guide).contains(
                "| " + status.path("status").asString() + " | " + status.path("hint").asString() + " |\n"));
        source.path("groups").forEach(group -> {
            assertThat(guide).contains("\n## " + group.path("title").asString() + "\n\n" + group.path("when").asString());
            group.path("entries").forEach(entry -> assertThat(guide).contains("| " + entry.path("message").asString()
                    + " | " + entry.path("cause").asString() + " | " + entry.path("action").asString() + " |\n"));
        });
    }

    @Test
    @DisplayName("every link in the documentation leads to a file in it, and it holds no key and no private address")
    void documentationIsSelfContained() throws IOException {
        Map<String, String> files = download("/api/documentation");

        files.forEach((name, text) -> {
            if (name.endsWith(".md")) {
                Matcher link = MARKDOWN_LINK.matcher(text);
                while (link.find()) {
                    String target = link.group(2).replaceAll("#.*", "");
                    if (target.isEmpty() || target.contains("://")) {
                        continue;
                    }
                    String path = Path.of(name).resolveSibling(target).normalize().toString().replace('\\', '/');
                    assertThat(files.keySet()).as(name + " links to " + target)
                            .anyMatch(file -> file.equals(path) || file.startsWith(path + "/"));
                }
            }
            assertThat(text).as(name).doesNotContainPattern(
                    "-----BEGIN|AIza[0-9A-Za-z_-]{30}|ya29\\.|gserviceaccount\\.com|parking-project-demo|local-data");
        });
    }

    /** A link to a document that participants do not get is plain text in what they get. */
    private static String withoutLinks(String text) {
        return MARKDOWN_LINK.matcher(text.replace("\r\n", "\n")).replaceAll("$1").strip();
    }

    private Map<String, String> download(String address) throws IOException {
        MvcTestResult answer = portal.get().uri(address).exchange();
        assertThat(answer).hasStatusOk().hasContentType("application/zip");
        Map<String, String> files = new LinkedHashMap<>();
        try (ZipInputStream zip =
                new ZipInputStream(new ByteArrayInputStream(answer.getResponse().getContentAsByteArray()))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    private static List<String> publishedContract() throws IOException {
        Path contract = Path.of("../../contract");
        try (Stream<Path> files = Files.walk(contract)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> contract.relativize(file).toString().replace('\\', '/'))
                    .filter(name -> name.matches("README.md|(openapi|schemas|examples)/.*") && !name.contains("run-files"))
                    .toList();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/my-app", "/my-app/guide/seed", "/my-app/new", "/my-app/setup/test-data?app=team-x&part=request", "/run", "/reports/r1", "/admin", "/admin/audit"})
    @DisplayName("every page of the portal can be opened by its address, for example after a reload")
    void pages(String address) {
        assertThat(portal.get().uri(address).exchange()).hasStatusOk().hasForwardedUrl("/index.html");
    }

    @Test
    @DisplayName("other websites and other host names get nothing")
    void otherWebsites() {
        assertThat(portal.get().uri("/api/applications").with(request -> {
            request.setServerName("attacker.example");
            return request;
        })).hasStatus(403);
        assertThat(portal.post().uri("/api/runs").header("Host", "localhost:8090")
                .header("Origin", "http://attacker.example")).hasStatus(403);
        assertThat(portal.post().uri("/api/runs").header("Host", "localhost:8090").header("Origin", "null"))
                .hasStatus(403);
        assertThat(portal.post().uri("/api/previews").header("Host", "localhost:8090")
                .header("Origin", "http://localhost:8090").contentType(MediaType.APPLICATION_JSON)
                .content("{\"configuration\":\"{}\",\"sampleSeedResponse\":\"{}\"}")).hasStatus(200)
                .containsHeader("Content-Security-Policy");
        assertThat(portal.post().uri("/api/previews").contentType(MediaType.APPLICATION_JSON)
                .content("x".repeat(1_000_001))).hasStatus(413);
    }
}

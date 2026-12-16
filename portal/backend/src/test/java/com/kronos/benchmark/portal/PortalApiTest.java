package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.core.validator.ContractSchema;
import jakarta.servlet.Filter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
        portal = MockMvcTester.from(context, builder -> builder.addFilters(filter).build());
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
                "configuration", request.path("configuration")));
        JsonFiles.write(data.result(runId), Map.of("runId", runId, "verdict", "PASS"));
        JsonFiles.writeText(data.run(runId).resolve("executions/trial/records.jsonl"), "{}\n");
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunStatus.State.FINISHED,
                RunStatus.Stage.PUBLISH, null, 1, 1, Instant.now(), Verdict.PASS, null));
        Files.delete(data.request(runId));
    }

    @Test
    @DisplayName("a configuration is stored exactly as written, with its mistakes explained")
    void saveConfiguration() throws IOException {
        String text = standard().replace("{{space.spaceId}}", "{{space.nothing}}");

        Answer saved = save("mock-standard", text);

        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.json().at("/summary/valid").asBoolean()).isFalse();
        assertThat(saved.json().at("/issues/0/location").asString()).startsWith("/operations/reserve");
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
        assertThat(send(HttpMethod.POST, "/api/runs", run("trial")).json().path("code").asString()).isEqualTo("BUSY");
    }

    @Test
    @DisplayName("a run is refused without a worker, with wrong options or with a wrong currency for official presets")
    void refuseRun() {
        ready();
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "race",
                "options", Map.of("users", 5))).json().path("code").asString()).isEqualTo("INVALID_OPTIONS");
        assertThat(send(HttpMethod.POST, "/api/runs", Map.of("applicationId", "mock-standard", "preset", "trial",
                "options", Map.of("users", 0))).status()).isEqualTo(400);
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
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunStatus.State.RUNNING,
                RunStatus.Stage.EXECUTE, "trial", 1, 1, Instant.now(), null, null));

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

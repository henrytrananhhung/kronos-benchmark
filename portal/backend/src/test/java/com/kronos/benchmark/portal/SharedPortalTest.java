package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.access.AccessChangeKind;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.DatabaseLink;
import com.kronos.benchmark.core.model.monitoring.ExecutionMetrics;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MetricAggregation;
import com.kronos.benchmark.core.model.monitoring.MetricGroup;
import com.kronos.benchmark.core.model.monitoring.MetricKind;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.ProjectDiscovery;
import com.kronos.benchmark.core.model.monitoring.ResourceAccess;
import com.kronos.benchmark.core.model.monitoring.ResourceResult;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Setting;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.monitoring.TargetState;
import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.GeneratorSamples;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStage;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.security.IapTokenVerifier;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.service.monitoring.MonitoringService;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.Filter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The portal as it is deployed for several people: every request carries a token as Identity-Aware Proxy sends it, signed
 * with a key of this test. Two participants and one administrator work with real files.
 */
@SpringBootTest
class SharedPortalTest {

    private static final String AUDIENCE = "/projects/1/global/backendServices/2";
    private static final String ANNA = "anna@example.com";
    private static final String BEN = "ben@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String CARL = "carl@example.com";
    private static final String TARGET = "https://parking.example.org";

    @TempDir
    private static Path directory;

    private static ECKey key;
    private static HttpServer keys;

    private final DataLayout data = new DataLayout(directory.resolve("data"));
    private MockMvcTester portal;

    @Autowired
    private RunRepository repository;

    @Autowired
    private MonitoringService monitoring;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws JOSEException, IOException {
        key = new ECKeyGenerator(Curve.P_256).keyID("k").generate();
        byte[] published = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        keys = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        keys.createContext("/keys", exchange -> {
            exchange.sendResponseHeaders(200, published.length);
            exchange.getResponseBody().write(published);
            exchange.close();
        });
        keys.start();
        registry.add("portal.data-directory", () -> directory.resolve("data").toString());
        registry.add("portal.secrets-directory", () -> directory.resolve("secrets").toString());
        registry.add("portal.auth.mode", () -> "IAP");
        registry.add("portal.auth.iap-audience", () -> AUDIENCE);
        registry.add("portal.auth.access-file", () -> directory.resolve("access.json").toString());
        registry.add("portal.monitoring.enabled", () -> "true");
        registry.add("portal.monitoring.service-account", () -> "kronos@example.iam.gserviceaccount.com");
        registry.add("portal.auth.iap-keys", () -> "http://127.0.0.1:" + keys.getAddress().getPort() + "/keys");
    }

    @AfterAll
    static void stopKeys() {
        keys.stop(0);
    }

    @BeforeEach
    void start(@Autowired WebApplicationContext context) throws IOException {
        // Under the lock of the scheduled tasks of the monitoring, so that none of them writes a file meanwhile.
        synchronized (monitoring) {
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
        }
        access("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + ANNA + "\", \"" + BEN + "\"]}");
        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now(), null));
        portal = MockMvcTester.from(context, builder -> builder.addFilters(
                context.getBean("localRequestFilter", Filter.class),
                context.getBean("identityFilter", Filter.class)).build());
    }

    /**
     * Administrators go to access.json; participants, written in the same text for brevity, go where the portal reads
     * them since decision 107: the snapshot that the monitor writes from the IAP policy, fresh and with changes enabled.
     */
    private static void access(String text) throws IOException {
        ObjectNode document = (ObjectNode) JsonMappers.standard().readTree(text);
        List<String> participants = document.path("participants").valueStream().map(JsonNode::asString).toList();
        document.remove("participants");
        accessFile(document.toString());
        snapshot(participants, Instant.now(), true);
    }

    /** access.json exactly as given; with {@code participants} it is the state before the switch (decision 107). */
    private static void accessFile(String text) throws IOException {
        Path file = directory.resolve("access.json");
        FileTime before = Files.exists(file) ? Files.getLastModifiedTime(file) : FileTime.from(Instant.now());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(before.toInstant().plusSeconds(1)));
    }

    private static void snapshot(List<String> participants, Instant readAt, boolean changes) throws IOException {
        DataLayout layout = new DataLayout(directory.resolve("data"));
        FileTime before = Files.exists(layout.participants()) ? Files.getLastModifiedTime(layout.participants())
                : FileTime.from(Instant.now());
        JsonFiles.write(layout.participants(), new ParticipantSnapshot(readAt, "BwY1", changes,
                List.of("example.com"), participants, List.of(), List.of(), null));
        Files.setLastModifiedTime(layout.participants(), FileTime.from(before.toInstant().plusSeconds(1)));
    }

    private record Answer(int status, String text) {

        JsonNode json() {
            return JsonMappers.standard().readTree(text);
        }

        /** Status and code together, so that a test names the exact refusal. */
        String outcome() {
            return status < 400 ? String.valueOf(status) : status + " " + json().path("code").asString();
        }
    }

    private static String token(String email) {
        try {
            Instant now = Instant.now();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("k").build(),
                    new JWTClaimsSet.Builder().issuer("https://cloud.google.com/iap").audience(AUDIENCE)
                            .subject("accounts.google.com:1").claim("email", email)
                            .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600))).build());
            jwt.sign(new ECDSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private Answer send(String person, HttpMethod method, String path, Object body, String... header) {
        MockMvcTester.MockMvcRequestBuilder request = portal.method(method).uri(path)
                .header(IapTokenVerifier.HEADER, token(person));
        if (header.length > 0) {
            request.header(header[0], header[1]);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(JsonMappers.standard().writeValueAsString(body));
        }
        var response = request.exchange().getResponse();
        try {
            return new Answer(response.getStatus(), response.getContentAsString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Answer get(String person, String path) {
        return send(person, HttpMethod.GET, path, null);
    }

    private Answer post(String person, String path) {
        return send(person, HttpMethod.POST, path, null);
    }

    private Answer delete(String person, String path) {
        return send(person, HttpMethod.DELETE, path, null);
    }

    private String configuration(String id, String baseUrl) {
        for (JsonNode example : get(ADMIN, "/api/examples").json()) {
            if (example.path("id").asString().equals("standard-seed")) {
                return example.path("configuration").asString().replace("\"mock-standard\"", "\"" + id + "\"")
                        .replace("http://mock:8080", baseUrl);
            }
        }
        throw new IllegalStateException("The example is missing");
    }

    private Answer create(String person, String id, String baseUrl) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id,
                Map.of("configuration", configuration(id, baseUrl)), "If-None-Match", "*");
    }

    private Answer change(String person, String id, String configuration, String revision) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id, Map.of("configuration", configuration),
                "If-Match", "\"" + revision + "\"");
    }

    private Answer saveKey(String person, String id) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/management-key", Map.of("key", "key-of-" + id));
    }

    private Answer approve(String person, String id, String origin) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/target-approval", Map.of("origin", origin));
    }

    private Answer startRun(String person, String id) {
        return send(person, HttpMethod.POST, "/api/runs", Map.of("applicationId", id, "preset", "trial"));
    }

    private Answer share(String person, String runId, String visibility) {
        return send(person, HttpMethod.PUT, "/api/runs/" + runId + "/visibility", Map.of("visibility", visibility));
    }

    /** An application of this person that is ready for a benchmark. */
    private void ready(String person, String id, String target) {
        assertThat(create(person, id, target).outcome()).isEqualTo("200");
        assertThat(saveKey(person, id).outcome()).isEqualTo("204");
        assertThat(approve(ADMIN, id, target).outcome()).isEqualTo("200");
    }

    private String queuedRun(String person, String id) {
        Answer answer = startRun(person, id);
        assertThat(answer.outcome()).as(answer.text()).isEqualTo("202");
        return answer.json().at("/run/runId").asString();
    }

    /** What the worker leaves behind for a finished run. */
    private void finish(String runId) throws IOException {
        JsonNode request = JsonFiles.read(data.request(runId), JsonNode.class);
        JsonFiles.write(data.runSpec(runId), Map.of("createdAt", request.path("requestedAt"), "preset", "trial",
                "configuration", request.path("configuration"), "workloads", List.of()));
        JsonFiles.writeText(data.result(runId), result(runId));
        JsonFiles.writeText(data.run(runId).resolve("executions/trial/records.jsonl"), "{}\n");
        status(runId, RunState.FINISHED);
        Files.delete(data.request(runId));
    }

    private void status(String runId, RunState state) {
        boolean finished = state == RunState.FINISHED;
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, state,
                finished ? RunStage.PUBLISH : RunStage.EXECUTE, null, 1, 1, Instant.now(),
                finished ? Verdict.PASS : null, null));
    }

    /** Everything that others may never read is marked with PRIVATE. */
    private static String result(String runId) {
        return """
                { "schemaVersion": "4", "runId": "%s", "preset": "trial", "verdict": "FAIL", "provisional": true,
                  "startedAt": "2026-12-20T10:00:00Z", "finishedAt": "2026-12-20T10:01:00Z",
                  "somethingNew": "PRIVATE-added-later",
                  "application": { "id": "parking-anna", "name": "Anna's parking", "baseUrl": "https://PRIVATE" },
                  "provisionalReasons": ["Limits are proposals"], "limits": { "timeoutSeconds": 30 },
                  "problems": ["seed answered PRIVATE-answer"],
                  "conformance": { "detail": "PRIVATE-login" },
                  "executions": [ {
                    "batchId": "PRIVATE-batch", "verdict": "FAIL", "correctness": "FAIL", "notes": ["PRIVATE-note"],
                    "workload": { "id": "trial", "type": "SUSTAINED", "users": 50 },
                    "metrics": { "submitted": 300, "answer": "PRIVATE-text", "latency": { "p95": 12.5, "mean": 9.5 },
                      "total": { "submitted": 300, "errorStatuses": { "TECHNICAL_ERROR": { "404": 2 } } },
                      "byOperation": { "reserve": { "submitted": 210,
                        "errorStatuses": { "TECHNICAL_ERROR": { "404": 2 } } } } },
                    "cleanup": { "detail": "PRIVATE-cleanup" },
                    "timing": { "loadStartedAt": "2026-12-20T10:00:27Z", "measuredFrom": "2026-12-20T10:00:30Z",
                      "measuredTo": "2026-12-20T10:03:30Z", "loadEndedAt": "2026-12-20T10:03:32Z" },
                    "checks": [
                      { "id": "reservation.unique-space", "group": "RESERVATION", "status": "FAIL",
                        "description": "One user per space", "expected": "0 doubles", "actual": "2 doubles",
                        "offenders": ["user PRIVATE-user"], "offenderCount": 2, "hint": "Lock the space" },
                      { "id": "reconciliation.audit-complete", "group": "RECONCILIATION", "status": "INCOMPLETE",
                        "actual": "The audit answer breaks the contract: PRIVATE-value", "offenders": [],
                        "offenderCount": 0 } ] } ] }
                """.formatted(runId);
    }

    private void keepTestData(String runId, String id, String baseUrl) {
        JsonFiles.write(data.openBatches().resolve(runId + ".json"), Map.of("batchId", "batch-" + runId, "runId", runId,
                "applicationId", id, "retained", true,
                "configuration", Map.of("application", Map.of("id", id, "baseUrl", baseUrl))));
    }

    private String finishedRun(String person, String id) throws IOException {
        String runId = queuedRun(person, id);
        finish(runId);
        return runId;
    }

    @Test
    @DisplayName("participants and administrators get in, others and removed participants do not")
    void signIn() throws IOException {
        assertThat(get(ANNA, "/api/me").json().path("admin").asBoolean()).isFalse();
        assertThat(get(ADMIN, "/api/me").json().path("admin").asBoolean()).isTrue();
        assertThat(get("stranger@example.com", "/api/me").outcome()).isEqualTo("403 NOT_REGISTERED");

        access("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + BEN + "\"]}");
        assertThat(get(ANNA, "/api/applications").outcome()).isEqualTo("403 NOT_REGISTERED");
        assertThat(get(BEN, "/api/applications").outcome()).isEqualTo("200");
    }

    @Test
    @DisplayName("an application ID belongs to its creator and is never taken over, also after its deletion")
    void applicationIds() {
        assertThat(create(ANNA, "parking-anna", TARGET).json().at("/summary/owner").asString()).isEqualTo(ANNA);

        assertThat(create(BEN, "parking-anna", "https://ben.example.org").outcome()).isEqualTo("409 ID_TAKEN");
        assertThat(create(ANNA, "parking-anna", "https://other.example.org").outcome()).isEqualTo("409 ID_EXISTS");
        assertThat(get(ANNA, "/api/applications/parking-anna").json().at("/summary/baseUrl").asString())
                .isEqualTo(TARGET);

        assertThat(delete(ANNA, "/api/applications/parking-anna").outcome()).isEqualTo("204");
        assertThat(create(BEN, "parking-anna", TARGET).outcome()).isEqualTo("409 ID_TAKEN");
        assertThat(create(ANNA, "parking-anna", TARGET).outcome()).as("the creator can come back").isEqualTo("200");
    }

    @Test
    @DisplayName("a change names the version it is based on, and an older version never overwrites a newer one")
    void staleSave() {
        String first = create(ANNA, "parking-anna", TARGET).json().at("/summary/revision").asString();
        String newer = configuration("parking-anna", TARGET).replace("\"USD\"", "\"SGD\"");

        assertThat(send(ANNA, HttpMethod.PUT, "/api/applications/parking-anna", Map.of("configuration", newer))
                .outcome()).isEqualTo("428 REVISION_REQUIRED");
        assertThat(change(ANNA, "parking-anna", newer, first).outcome()).isEqualTo("200");
        assertThat(change(ANNA, "parking-anna", configuration("parking-anna", TARGET), first).outcome())
                .isEqualTo("412 CHANGED_ELSEWHERE");
        assertThat(get(ANNA, "/api/applications/parking-anna").json().path("configuration").asString())
                .isEqualTo(newer);

        assertThat(delete(ANNA, "/api/applications/parking-anna").outcome()).isEqualTo("204");
        assertThat(change(ANNA, "parking-anna", newer, first).outcome()).isEqualTo("412 CHANGED_ELSEWHERE");
    }

    @Test
    @DisplayName("importing and saving needs no approval, also for an address that is not allowed for load")
    void saveFreely() {
        JsonNode saved = create(ANNA, "parking-anna", "http://10.0.0.5:8080").json();

        assertThat(saved.at("/summary/target/status").asString()).isEqualTo("NOT_ALLOWED");
        assertThat(saved.at("/summary/valid").asBoolean()).isTrue();
        assertThat(create(ANNA, "parking-two", TARGET).json().at("/summary/target/status").asString())
                .isEqualTo("WAITING");
    }

    @Test
    @DisplayName("for other participants an application and its private runs do not exist, at no endpoint")
    void isolation() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        keepTestData(runId, "parking-anna", TARGET);
        String revision = get(ANNA, "/api/applications/parking-anna").json().at("/summary/revision").asString();

        assertThat(get(BEN, "/api/applications").json()).isEmpty();
        assertThat(get(BEN, "/api/runs").json()).isEmpty();
        assertThat(List.of(
                get(BEN, "/api/applications/parking-anna"),
                saveKey(BEN, "parking-anna"),
                delete(BEN, "/api/applications/parking-anna"),
                approve(BEN, "parking-anna", TARGET),
                delete(BEN, "/api/applications/parking-anna/target-approval"),
                startRun(BEN, "parking-anna"),
                get(BEN, "/api/runs/in-the-way?applicationId=parking-anna"),
                get(BEN, "/api/runs/" + runId),
                get(BEN, "/api/runs/" + runId + "/result"),
                get(BEN, "/api/runs/" + runId + "/evidence"),
                get(BEN, "/api/runs/" + runId + "/cases"),
                post(BEN, "/api/runs/" + runId + "/cancel"),
                post(BEN, "/api/runs/" + runId + "/cleanup"),
                share(BEN, runId, "SHARED"),
                delete(BEN, "/api/runs/" + runId)))
                .extracting(Answer::outcome).containsOnly("404 NOT_FOUND");
        assertThat(change(BEN, "parking-anna", configuration("parking-anna", TARGET), revision).outcome())
                .isEqualTo("409 ID_TAKEN");
        assertThat(get(BEN, "/api/worker").text()).doesNotContain("parking-anna").doesNotContain(runId);

        assertThat(get(ANNA, "/api/applications/parking-anna").json().at("/summary/keySaved").asBoolean()).isTrue();
        assertThat(get(ADMIN, "/api/applications").json()).hasSize(1);
        assertThat(get(ADMIN, "/api/runs/" + runId + "/result").outcome()).isEqualTo("200");
    }

    @Test
    @DisplayName("a report is private until its owner shares it, and private again when the owner takes it back")
    void visibility() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        assertThat(get(ANNA, "/api/runs").json().at("/0/visibility").asString()).isEqualTo("PRIVATE");

        assertThat(share(ANNA, runId, "SHARED").json().at("/run/visibility").asString()).isEqualTo("SHARED");

        JsonNode listed = get(BEN, "/api/runs").json().path(0);
        assertThat(listed.path("applicationId").asString()).isEqualTo("parking-anna");
        assertThat(listed.path("owner").asString()).isEqualTo(ANNA);
        assertThat(listed.path("managed").asBoolean()).isFalse();
        assertThat(listed.path("baseUrl").isNull()).isTrue();
        assertThat(get(BEN, "/api/runs/" + runId).outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/runs/" + runId + "/result").outcome()).isEqualTo("200");
        assertThat(List.of(
                get(BEN, "/api/runs/" + runId + "/evidence"),
                get(BEN, "/api/runs/" + runId + "/cases"),
                post(BEN, "/api/runs/" + runId + "/cancel"),
                post(BEN, "/api/runs/" + runId + "/cleanup"),
                share(BEN, runId, "PRIVATE"),
                delete(BEN, "/api/runs/" + runId)))
                .extracting(Answer::outcome).containsOnly("403 FORBIDDEN");
        assertThat(get(BEN, "/api/applications/parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(startRun(BEN, "parking-anna").outcome()).isEqualTo("404 NOT_FOUND");

        assertThat(share(ANNA, runId, "PRIVATE").outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/runs").json()).isEmpty();
        assertThat(get(BEN, "/api/runs/" + runId).outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(get(BEN, "/api/runs/" + runId + "/result").outcome()).isEqualTo("404 NOT_FOUND");
    }

    @Test
    @DisplayName("a shared report shows verdict, measurements and checks, and nothing that can quote the application")
    void sharedResult() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        share(ANNA, runId, "SHARED");

        Answer shared = get(BEN, "/api/runs/" + runId + "/result");

        assertThat(shared.text()).doesNotContain("PRIVATE").doesNotContain("somethingNew").doesNotContain("baseUrl");
        JsonNode result = shared.json();
        assertThat(result.path("shared").asBoolean()).isTrue();
        assertThat(result.path("verdict").asString()).isEqualTo("FAIL");
        JsonNode execution = result.at("/executions/0");
        assertThat(execution.at("/metrics/latency/p95").asDouble()).isEqualTo(12.5);
        assertThat(execution.at("/metrics/latency/mean").asDouble()).isEqualTo(9.5);
        assertThat(execution.at("/metrics/total/submitted").asInt()).isEqualTo(300);
        assertThat(execution.at("/metrics/byOperation/reserve/submitted").asInt()).isEqualTo(210);
        assertThat(shared.text()).as("the HTTP status of errors").doesNotContain("errorStatuses");
        assertThat(execution.path("correctness").asString()).isEqualTo("FAIL");
        assertThat(execution.at("/checks/0/actual").asString()).isEqualTo("2 doubles");
        assertThat(execution.at("/checks/0/offenderCount").asInt()).isEqualTo(2);
        assertThat(execution.at("/checks/1/actual").asString()).startsWith("Evidence is missing");
        assertThat(get(ANNA, "/api/runs/" + runId + "/result").text()).isEqualTo(result(runId));
        assertThat(get(ADMIN, "/api/runs/" + runId + "/result").text()).isEqualTo(result(runId));
    }

    @Test
    @DisplayName("a run without a known owner, and one that is not finished, are seen only by those who manage them")
    void ownerless() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String runId = queuedRun(ANNA, "parking-anna");
        share(ANNA, runId, "SHARED");
        assertThat(get(BEN, "/api/runs/" + runId).outcome()).as("not finished").isEqualTo("404 NOT_FOUND");

        finish(runId);
        Files.delete(data.runOwnership(runId));
        assertThat(get(ANNA, "/api/runs/" + runId).outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(get(ADMIN, "/api/runs/" + runId).json().at("/run/visibility").asString()).isEqualTo("PRIVATE");
    }

    @Test
    @DisplayName("only an administrator deletes a report, and only this one")
    void deleteReport() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String kept = finishedRun(ANNA, "parking-anna");
        String runId = finishedRun(ANNA, "parking-anna");

        assertThat(delete(ANNA, "/api/runs/" + runId).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(data.result(runId)).exists();
        assertThat(delete(ADMIN, "/api/runs/" + runId).outcome()).isEqualTo("204");

        assertThat(data.run(runId)).doesNotExist();
        assertThat(get(ADMIN, "/api/runs/" + runId).outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(get(ANNA, "/api/runs").json()).hasSize(1);
        assertThat(data.run(kept).resolve("executions/trial/records.jsonl")).exists();
        assertThat(get(ANNA, "/api/applications/parking-anna").json().at("/summary/keySaved").asBoolean()).isTrue();

        assertThat(delete(ANNA, "/api/applications/parking-anna").outcome()).isEqualTo("204");
        assertThat(get(ANNA, "/api/runs/" + kept + "/result").outcome())
                .as("deleting the application keeps its reports").isEqualTo("200");
    }

    @Test
    @DisplayName("no report is deleted while its run waits or works, or while its test data may still exist")
    void refuseReportDeletion() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String runId = queuedRun(ANNA, "parking-anna");
        String path = "/api/runs/" + runId;
        assertThat(delete(ADMIN, path).outcome()).as("waiting").isEqualTo("409 RUN_ACTIVE");

        status(runId, RunState.RUNNING);
        assertThat(delete(ADMIN, path).outcome()).as("running").isEqualTo("409 RUN_ACTIVE");

        finish(runId);
        JsonFiles.write(data.activeRun(), Map.of("runId", runId));
        assertThat(delete(ADMIN, path).outcome()).as("the worker still works on it").isEqualTo("409 RUN_ACTIVE");

        Files.delete(data.activeRun());
        keepTestData(runId, "parking-anna", TARGET);
        assertThat(delete(ADMIN, path).outcome()).as("kept").isEqualTo("409 TEST_DATA_LEFT");
        assertThat(post(ANNA, path + "/cleanup").outcome()).isEqualTo("202");
        Files.delete(data.openBatches().resolve(runId + ".json"));
        assertThat(delete(ADMIN, path).outcome()).as("the cleanup is not finished").isEqualTo("409 TEST_DATA_LEFT");

        assertThat(data.result(runId)).exists();
        Files.delete(data.cleanupRequest(runId));
        assertThat(delete(ADMIN, path).outcome()).isEqualTo("204");
    }

    @Test
    @DisplayName("a deletion that was interrupted hides the report at once and is completed at the next start")
    void interruptedDeletion() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String kept = finishedRun(ANNA, "parking-anna");
        String runId = finishedRun(ANNA, "parking-anna");
        delete(ADMIN, "/api/runs/" + runId);
        JsonFiles.writeText(data.result(runId), result(runId));
        JsonFiles.writeText(data.run(runId).resolve("infrastructure.json"), "{}");

        assertThat(get(ADMIN, "/api/runs/" + runId).outcome()).isEqualTo("404 NOT_FOUND");
        repository.finishDeletions();

        assertThat(data.run(runId)).doesNotExist();
        assertThat(data.result(kept)).exists();
    }

    @Test
    @DisplayName("load goes only to a destination that an administrator approved, for its owner and until it changes")
    void targetApproval() {
        create(ANNA, "parking-anna", TARGET + "/api");
        saveKey(ANNA, "parking-anna");
        assertThat(startRun(ANNA, "parking-anna").outcome()).isEqualTo("409 TARGET_NOT_APPROVED");
        assertThat(startRun(ADMIN, "parking-anna").outcome()).as("an administrator approves first as well")
                .isEqualTo("409 TARGET_NOT_APPROVED");
        assertThat(approve(ANNA, "parking-anna", TARGET).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(approve(ADMIN, "parking-anna", "https://old.example.org").outcome()).isEqualTo("409 TARGET_CHANGED");

        JsonNode target = approve(ADMIN, "parking-anna", TARGET).json().at("/summary/target");
        assertThat(target.path("status").asString()).isEqualTo("APPROVED");
        assertThat(target.path("approvedBy").asString()).isEqualTo(ADMIN);

        assertThat(create(ANNA, "parking-two", TARGET).json().at("/summary/target/status").asString())
                .as("same owner, same destination").isEqualTo("APPROVED");
        assertThat(create(BEN, "parking-ben", TARGET).json().at("/summary/target/status").asString())
                .as("another owner").isEqualTo("WAITING");
        JsonNode moved = change(ANNA, "parking-two", configuration("parking-two", "https://moved.example.org"),
                get(ANNA, "/api/applications/parking-two").json().at("/summary/revision").asString()).json();
        assertThat(moved.at("/summary/target/status").asString()).as("another destination").isEqualTo("WAITING");

        assertThat(delete(ANNA, "/api/applications/parking-anna/target-approval").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(delete(ADMIN, "/api/applications/parking-anna/target-approval").outcome()).isEqualTo("200");
        assertThat(startRun(ANNA, "parking-anna").outcome()).isEqualTo("409 TARGET_NOT_APPROVED");
        assertThat(approve(ADMIN, "parking-anna", TARGET).outcome()).isEqualTo("200");
        assertThat(startRun(ANNA, "parking-anna").outcome()).isEqualTo("202");
    }

    @Test
    @DisplayName("an address without https on the standard port cannot be approved")
    void onlyHttps() {
        for (String address : List.of("http://parking.example.org", "https://parking.example.org:8443")) {
            String id = "parking-" + address.length();
            create(ANNA, id, address);
            saveKey(ANNA, id);
            assertThat(approve(ADMIN, id, address).outcome()).as(address).isEqualTo("422 TARGET_NOT_ALLOWED");
            assertThat(startRun(ANNA, id).outcome()).as(address).isEqualTo("422 TARGET_NOT_ALLOWED");
        }
    }

    @Test
    @DisplayName("one benchmark at a time: the others learn that Kronos is busy, and nothing about it")
    void busy() {
        ready(ANNA, "parking-anna", TARGET);
        ready(BEN, "parking-ben", "https://ben.example.org");
        assertThat(get(BEN, "/api/worker").json().path("busy").asBoolean()).isFalse();

        String runId = queuedRun(ANNA, "parking-anna");
        JsonFiles.write(data.activeRun(), Map.of("runId", runId));

        Answer refused = startRun(BEN, "parking-ben");
        assertThat(refused.outcome()).isEqualTo("409 BUSY");
        assertThat(refused.text()).doesNotContain(runId).doesNotContain(ANNA).doesNotContain("parking-anna");
        JsonNode worker = get(BEN, "/api/worker").json();
        assertThat(worker.path("busy").asBoolean()).isTrue();
        assertThat(worker.path("activeRunId").isNull()).isTrue();
        assertThat(get(ANNA, "/api/worker").json().path("activeRunId").asString()).isEqualTo(runId);
        assertThat(get(ADMIN, "/api/worker").json().path("activeRunId").asString()).isEqualTo(runId);
        assertThat(get(BEN, "/api/runs").json()).isEmpty();
    }

    @Test
    @DisplayName("kept test data of somebody else blocks the same address, and only its owner or an administrator removes it")
    void keptBySomebodyElse() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        ready(BEN, "parking-ben", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        keepTestData(runId, "parking-anna", TARGET);

        assertThat(get(BEN, "/api/runs/in-the-way?applicationId=parking-ben").json()).isEmpty();
        Answer refused = send(BEN, HttpMethod.POST, "/api/runs", Map.of("applicationId", "parking-ben",
                "preset", "trial", "cleanUpFirst", List.of("batch-" + runId)));
        assertThat(refused.outcome()).as("also when its batch is named").isEqualTo("409 KEPT_BY_SOMEBODY_ELSE");
        assertThat(refused.text()).doesNotContain(runId).doesNotContain(ANNA);
        assertThat(data.requests()).isEmptyDirectory();

        assertThat(startRun(ANNA, "parking-anna").outcome()).isEqualTo("409 PENDING_CLEANUP");
        assertThat(post(ADMIN, "/api/runs/" + runId + "/cleanup").outcome()).isEqualTo("202");
        assertThat(data.cleanupRequest(runId)).exists();
    }

    @Test
    @DisplayName("an administrator can look after the application and the run of a participant, who stays the owner")
    void administratorHelps() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String revision = get(ADMIN, "/api/applications/parking-anna").json().at("/summary/revision").asString();
        assertThat(change(ADMIN, "parking-anna", configuration("parking-anna", TARGET).replace("USD", "SGD"), revision)
                .json().at("/summary/owner").asString()).isEqualTo(ANNA);

        String runId = queuedRun(ADMIN, "parking-anna");
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/owner").asString()).isEqualTo(ANNA);
        assertThat(post(ADMIN, "/api/runs/" + runId + "/cancel").outcome()).isEqualTo("202");
        finish(runId);
        Files.deleteIfExists(data.cancelRequest(runId));
        assertThat(delete(ADMIN, "/api/applications/parking-anna").outcome()).isEqualTo("204");
    }

    @Test
    @DisplayName("there is no limit of runs unless an administrator sets one, and it is not for administrators")
    void optionalLimit() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        for (int i = 0; i < 3; i++) {
            finishedRun(ANNA, "parking-anna");
        }
        access("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + ANNA + "\"], \"maxRunsPerDay\": 3}");

        assertThat(startRun(ANNA, "parking-anna").outcome()).isEqualTo("409 RUN_LIMIT");
        assertThat(startRun(ADMIN, "parking-anna").outcome()).isEqualTo("202");
    }

    private Answer grant(String person, String id, String email) {
        return grant(person, id, email, "RUNNER");
    }

    private Answer grant(String person, String id, String email, String role) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/access/" + email, Map.of("role", role));
    }

    private Answer revoke(String person, String id, String email) {
        return delete(person, "/api/applications/" + id + "/access/" + email);
    }

    private void withCarl() throws IOException {
        access("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + ANNA + "\", \"" + BEN + "\", \""
                + CARL + "\"]}");
    }

    @Test
    @DisplayName("an application is private until its owner shares it with a registered participant")
    void shareApplication() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        assertThat(get(BEN, "/api/applications/parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(startRun(BEN, "parking-anna").outcome()).isEqualTo("404 NOT_FOUND");

        JsonNode access = get(ANNA, "/api/applications/parking-anna/access").json();
        assertThat(access.path("grants")).isEmpty();
        assertThat(access.path("everyone").isNull()).isTrue();
        assertThat(access.path("candidates").toString()).contains(BEN).contains(CARL).doesNotContain(ANNA);
        assertThat(grant(ANNA, "parking-anna", "outsider@example.com").outcome()).isEqualTo("422 NOT_A_PARTICIPANT");
        assertThat(grant(ANNA, "parking-anna", ANNA).outcome()).isEqualTo("422 NOT_A_PARTICIPANT");
        assertThat(grant(ANNA, "parking-anna", "Ben@Example.com").outcome()).isEqualTo("200");
        assertThat(grant(ANNA, "parking-anna", BEN).json().path("grants")).hasSize(1);
        assertThat(grant(ANNA, "parking-anna", BEN, "OWNER").outcome()).isEqualTo("422 INVALID_ROLE");

        JsonNode summary = get(BEN, "/api/applications").json().get(0);
        assertThat(summary.path("id").asString()).isEqualTo("parking-anna");
        assertThat(summary.path("owner").asString()).isEqualTo(ANNA);
        assertThat(summary.path("managed").asBoolean()).isFalse();
        assertThat(summary.path("role").asString()).isEqualTo("RUNNER");
        assertThat(summary.path("sharing").isNull()).as("who else has access is for the owner").isTrue();
        assertThat(summary.at("/target/status").asString()).isEqualTo("APPROVED");
        JsonNode owners = get(ANNA, "/api/applications").json().get(0);
        assertThat(owners.path("managed").asBoolean()).isTrue();
        assertThat(owners.at("/sharing/grants/0/email").asString()).isEqualTo(BEN);
        assertThat(owners.at("/sharing/grants/0/role").asString()).isEqualTo("RUNNER");
        assertThat(owners.at("/sharing/grants/0/grantedBy").asString()).isEqualTo(ANNA);
        assertThat(owners.path("role").asString()).isEqualTo("OWNER");
        assertThat(get(CARL, "/api/applications").json()).isEmpty();
        assertThat(get(CARL, "/api/applications/parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
    }

    @Test
    @DisplayName("a runner runs the application and reads all its runs, and cannot change it, its key, its access or reports")
    void sharedRights() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        String private0 = finishedRun(ANNA, "parking-anna");
        grant(ANNA, "parking-anna", BEN);

        String runId = queuedRun(BEN, "parking-anna");
        JsonNode run = get(BEN, "/api/runs/" + runId).json().path("run");
        assertThat(run.path("owner").asString()).as("the run belongs to the application's owner").isEqualTo(ANNA);
        assertThat(run.path("startedBy").asString()).isEqualTo(BEN);
        assertThat(run.path("managed").asBoolean()).isTrue();
        assertThat(run.path("mayControl").asBoolean()).isTrue();
        assertThat(run.path("report").asBoolean()).isTrue();
        assertThat(run.path("mayShare").asBoolean()).isFalse();
        assertThat(post(BEN, "/api/runs/" + runId + "/cancel").outcome()).isEqualTo("202");
        finish(runId);
        Files.deleteIfExists(data.cancelRequest(runId));
        assertThat(get(BEN, "/api/runs/" + runId + "/result").outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/runs/" + runId + "/result").text()).contains("PRIVATE-batch");
        assertThat(get(BEN, "/api/runs/" + runId + "/evidence").outcome()).as("the evidence holds the setup")
                .isEqualTo("403 FORBIDDEN");
        assertThat(get(ANNA, "/api/runs/" + runId + "/evidence").outcome()).isEqualTo("200");
        keepTestData(runId, "parking-anna", TARGET);
        assertThat(post(BEN, "/api/runs/" + runId + "/cleanup").outcome()).isEqualTo("202");

        JsonNode opened = get(BEN, "/api/applications/parking-anna").json();
        assertThat(opened.path("configuration").isNull()).as("no copy of the owner's setup").isTrue();
        String revision = opened.at("/summary/revision").asString();
        assertThat(change(BEN, "parking-anna", configuration("parking-anna", TARGET).replace("USD", "SGD"), revision)
                .outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(saveKey(BEN, "parking-anna").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(delete(BEN, "/api/applications/parking-anna").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(BEN, "/api/applications/parking-anna/access").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(grant(BEN, "parking-anna", CARL).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(revoke(BEN, "parking-anna", BEN).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(approve(BEN, "parking-anna", TARGET).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(delete(BEN, "/api/applications/parking-anna/target-approval").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(share(BEN, runId, "SHARED").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(delete(BEN, "/api/runs/" + runId).outcome()).isEqualTo("403 FORBIDDEN");

        assertThat(get(BEN, "/api/runs/" + private0).outcome()).as("a role covers the runs from before the grant")
                .isEqualTo("200");
        assertThat(get(BEN, "/api/runs/" + private0 + "/result").text()).contains("PRIVATE-batch");
        assertThat(get(BEN, "/api/runs/" + private0 + "/cases").outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/runs/" + private0).json().at("/run/mayControl").asBoolean())
                .as("a runner controls only the runs this person started").isFalse();
        assertThat(get(BEN, "/api/runs/" + private0 + "/evidence").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(BEN, "/api/runs").json().toString()).contains(runId).contains(private0);
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/startedBy").asString()).isEqualTo(BEN);
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/mayShare").asBoolean()).isTrue();
        assertThat(share(ANNA, runId, "SHARED").outcome()).isEqualTo("200");
        JsonNode shared = get(CARL, "/api/runs/" + runId).json().path("run");
        assertThat(shared.path("startedBy").isNull()).as("readers of a shared report do not learn who started it")
                .isTrue();
        assertThat(shared.path("managed").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("revoking stops runs and reports; the person keeps following and cleaning up the unfinished runs started before")
    void revokeAccess() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        String runId = queuedRun(BEN, "parking-anna");

        assertThat(revoke(ANNA, "parking-anna", BEN).json().path("grants")).isEmpty();
        assertThat(get(BEN, "/api/applications/parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
        status(runId, RunState.RUNNING);
        assertThat(startRun(BEN, "parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
        Answer active = get(BEN, "/api/runs/" + runId);
        assertThat(active.outcome()).as("the active run goes on, and stays readable").isEqualTo("200");
        assertThat(active.json().at("/run/state").asString()).isEqualTo("RUNNING");

        finish(runId);
        keepTestData(runId, "parking-anna", TARGET);
        assertThat(get(BEN, "/api/runs/" + runId).json().at("/run/report").asBoolean()).isFalse();
        assertThat(get(BEN, "/api/runs/" + runId + "/result").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(BEN, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(BEN, "/api/runs/" + runId + "/cases").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(BEN, "/api/worker").json().path("pendingCleanups").toString()).contains(runId);
        assertThat(get(ANNA, "/api/runs/in-the-way?applicationId=parking-anna").json().toString()).contains(runId);
        assertThat(post(BEN, "/api/runs/" + runId + "/cleanup").outcome()).isEqualTo("202");
        assertThat(revoke(ANNA, "parking-anna", BEN).outcome()).as("revoking twice changes nothing").isEqualTo("200");

        Files.deleteIfExists(data.cleanupRequest(runId));
        Files.delete(data.openBatches().resolve(runId + ".json"));
        assertThat(get(BEN, "/api/runs/" + runId).outcome()).as("a finished and clean run is gone for the person")
                .isEqualTo("404 NOT_FOUND");
        assertThat(get(BEN, "/api/runs").json().toString()).doesNotContain(runId);
    }

    @Test
    @DisplayName("who may run the application learns which run keeps Kronos busy; everybody else learns only that it is")
    void busyWithSharedApplication() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        String runId = queuedRun(BEN, "parking-anna");

        JsonNode owner = get(ANNA, "/api/worker").json();
        assertThat(owner.path("busy").asBoolean()).isTrue();
        assertThat(owner.at("/busyWith/applicationId").asString()).isEqualTo("parking-anna");
        assertThat(owner.at("/busyWith/queued").asBoolean()).isTrue();
        assertThat(owner.at("/busyWith/yours").asBoolean()).isFalse();
        assertThat(owner.at("/busyWith/startedBy").asString()).isEqualTo(BEN);

        JsonNode starter = get(BEN, "/api/worker").json();
        assertThat(starter.at("/busyWith/yours").asBoolean()).isTrue();
        assertThat(starter.at("/busyWith/startedBy").isNull()).as("only the owner sees who started it").isTrue();

        JsonNode stranger = get(CARL, "/api/worker").json();
        assertThat(stranger.path("busy").asBoolean()).isTrue();
        assertThat(stranger.path("busyWith").isNull()).isTrue();
        assertThat(stranger.toString()).doesNotContain("parking-anna").doesNotContain(runId);

        status(runId, RunState.RUNNING);
        revoke(ANNA, "parking-anna", BEN);
        JsonNode revoked = get(BEN, "/api/worker").json();
        assertThat(revoked.at("/busyWith/runId").asString()).as("the starter still follows the run").isEqualTo(runId);
        assertThat(revoked.at("/busyWith/queued").asBoolean()).isFalse();

        finish(runId);
        assertThat(get(ANNA, "/api/worker").json().path("busyWith").isNull()).isTrue();
    }

    @Test
    @DisplayName("kept test data of a person with access blocks the owner only until the owner agrees to its cleanup")
    void keptByPersonWithAccess() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        String ownersRun = finishedRun(ANNA, "parking-anna");
        keepTestData(ownersRun, "parking-anna", TARGET);

        Answer refused = startRun(BEN, "parking-anna");
        assertThat(refused.outcome()).isEqualTo("409 KEPT_BY_SOMEBODY_ELSE");
        assertThat(refused.text()).contains("the person who started that benchmark", "owner of the application")
                .doesNotContain(ownersRun);
        assertThat(post(BEN, "/api/runs/" + ownersRun + "/cleanup").outcome()).isEqualTo("403 FORBIDDEN");
    }

    @Test
    @DisplayName("deleting a shared application ends every access, and its ID stays reserved")
    void deleteShared() {
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        assertThat(delete(ANNA, "/api/applications/parking-anna").outcome()).isEqualTo("204");

        assertThat(get(BEN, "/api/applications").json()).isEmpty();
        assertThat(create(ANNA, "parking-anna", TARGET).outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/applications").json()).as("a new application with the same ID is not shared")
                .isEmpty();
        assertThat(create(BEN, "parking-anna", TARGET).outcome()).isEqualTo("409 ID_TAKEN");
    }

    private static final String PROJECT = "private-project-1";

    private static Map<String, Object> settings(String projectId, String service) {
        return Map.of("projectId", projectId, "resources",
                List.of(Map.of("type", "CLOUD_RUN", "name", service, "region", "asia-southeast1")));
    }

    private Answer setUp(String person, String id, String projectId) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/monitoring",
                settings(projectId, "private-service"));
    }

    private Answer approveProject(String person, String id, String projectId) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/monitoring/approval",
                Map.of("projectId", projectId));
    }

    private Answer hosting(String person, String id, String where) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/monitoring/hosting", Map.of("where", where));
    }

    /** An application of Anna whose infrastructure may be read. */
    private void monitored() {
        ready(ANNA, "parking-anna", TARGET);
        assertThat(setUp(ANNA, "parking-anna", PROJECT).outcome()).isEqualTo("200");
        assertThat(approveProject(ADMIN, "parking-anna", PROJECT).outcome()).isEqualTo("200");
    }

    private MonitoringRequest request(String runId) {
        return JsonFiles.read(data.monitoringRequest(runId), MonitoringRequest.class);
    }

    /** What the monitor writes at the end of a collection. */
    private void collected(String runId, MissingReason cpuProblem) {
        MonitoringRequest request = request(runId);
        Metric cpu = new Metric("cpu", "CPU per instance, mean", MetricGroup.CPU, "%", "cpu", MetricKind.OBSERVED, true,
                MetricAggregation.AVERAGE, 41.5, 77.5, List.of(new Metric.Point(0, 77.5)), null);
        List<Snapshot> snapshots = List.of(
                new Snapshot(Instant.parse("2026-12-20T09:59:00Z"), "private-service-00001",
                        List.of(new Setting("cpu", "CPU per instance", "2", "vCPU"))),
                new Snapshot(Instant.parse("2026-12-20T10:04:00Z"), "private-service-00002",
                        List.of(new Setting("cpu", "CPU per instance", "4", "vCPU"))));
        JsonFiles.write(data.monitoringResult(runId), new MonitoringResult("1", runId, request.token(), 1, null, true,
                Instant.now(), List.of(new ResourceResult("cloud-run-1", ResourceType.CLOUD_RUN, PROJECT,
                        "private-service", "asia-southeast1", snapshots, null, List.of(new ExecutionMetrics("trial",
                        List.of(cpuProblem == null ? cpu : cpu.missing(cpuProblem))))))));
    }

    private JsonNode infrastructure(String person, String runId) {
        Answer answer = get(person, "/api/runs/" + runId + "/infrastructure");
        assertThat(answer.outcome()).isEqualTo("200");
        return answer.json();
    }

    @Test
    @DisplayName("only who manages the application sets up its monitoring, and only an administrator approves the project")
    void monitoringRights() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        String path = "/api/applications/parking-anna/monitoring";

        Answer saved = setUp(ANNA, "parking-anna", PROJECT);
        assertThat(saved.json().path("status").asString()).isEqualTo("WAITING");
        assertThat(saved.json().path("grantCommands")).hasSize(3).allSatisfy(command -> assertThat(command.asString())
                .contains("add-iam-policy-binding " + PROJECT, "kronos@example.iam.gserviceaccount.com", ".viewer"));
        assertThat(saved.json().path("grantCommands").toString()).as("required kinds, also those not named")
                .contains("roles/monitoring.viewer", "roles/run.viewer", "roles/cloudsql.viewer");
        assertThat(saveResources(ANNA, SERVICE, CACHE).json().path("grantCommands").toString())
                .as("the role for Redis only for who names one").contains("roles/redis.viewer");
        setUp(ANNA, "parking-anna", PROJECT);
        assertThat(get(BEN, path).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(setUp(BEN, "parking-anna", PROJECT).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(CARL, path).outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(post(CARL, path + "/check").outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(approveProject(ANNA, "parking-anna", PROJECT).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(approveProject(ADMIN, "parking-anna", "another-project").outcome()).isEqualTo("409 PROJECT_CHANGED");
        assertThat(approveProject(ADMIN, "parking-anna", PROJECT).json().path("status").asString()).isEqualTo("APPROVED");

        assertThat(get(ANNA, "/api/applications/parking-anna").json().at("/summary/monitoring").asString())
                .isEqualTo("APPROVED");
        assertThat(get(BEN, "/api/applications/parking-anna").text()).doesNotContain(PROJECT);
        assertThat(get(BEN, "/api/applications/parking-anna").json().at("/summary/monitoring").isNull()).isTrue();
        assertThat(get(ANNA, "/api/applications/parking-anna").text()).as("the configuration knows nothing of it")
                .doesNotContain(PROJECT);
        // Another project of the same owner, and the same project of another owner, need their own approval.
        assertThat(setUp(ANNA, "parking-anna", "another-project").json().path("status").asString()).isEqualTo("WAITING");
        ready(BEN, "parking-ben", TARGET);
        assertThat(setUp(BEN, "parking-ben", PROJECT).json().path("status").asString()).isEqualTo("WAITING");
    }

    @Test
    @DisplayName("names that could change a filter or an address are refused")
    void monitoringNames() {
        ready(ANNA, "parking-anna", TARGET);
        String path = "/api/applications/parking-anna/monitoring";
        for (Map<String, Object> bad : List.of(settings("x/../other", "service"), settings(PROJECT, "a\" OR \"b"),
                settings(PROJECT, "Service"), Map.of("projectId", PROJECT, "resources", List.of()),
                Map.<String, Object>of("projectId", PROJECT, "resources", List.of(Map.of("type", "KRONOS_VM", "name", "vm"))))) {
            assertThat(send(ANNA, HttpMethod.PUT, path, bad).outcome()).isEqualTo("422 INVALID_MONITORING");
        }
        assertThat(get(ANNA, path).json().path("status").asString()).isEqualTo("NOT_SET_UP");
    }

    @Test
    @DisplayName("access is checked only in an approved project, and an older answer does not count")
    void accessCheck() {
        ready(ANNA, "parking-anna", TARGET);
        setUp(ANNA, "parking-anna", PROJECT);
        String path = "/api/applications/parking-anna/monitoring";
        assertThat(post(ANNA, path + "/check").outcome()).isEqualTo("409 PROJECT_NOT_APPROVED");
        approveProject(ADMIN, "parking-anna", PROJECT);
        assertThat(post(ANNA, path + "/check").outcome()).isEqualTo("409 NO_MONITOR");
        assertThat(data.accessCheckRequest("parking-anna")).doesNotExist();

        JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(Instant.now(), null));
        assertThat(post(ANNA, path + "/check").json().path("checking").asBoolean()).isTrue();
        AccessCheckRequest asked = JsonFiles.read(data.accessCheckRequest("parking-anna"), AccessCheckRequest.class);
        MonitoredResource service = asked.target().resources().getFirst();
        List<ResourceAccess> entries =
                List.of(new ResourceAccess(service, MissingReason.NO_PERMISSION, null));
        JsonFiles.write(data.accessCheckResult("parking-anna"), new AccessCheckResult("old", Instant.now(), entries));
        assertThat(get(ANNA, path).json().path("check").isNull()).isTrue();
        JsonFiles.write(data.accessCheckResult("parking-anna"),
                new AccessCheckResult(asked.token(), Instant.now(), entries));
        assertThat(get(ANNA, path).json().at("/check/resources/0/configuration").asString()).isEqualTo("NO_PERMISSION");

        setUp(ANNA, "parking-anna", PROJECT);
        assertThat(get(ANNA, path).json().path("check").isNull()).as("settings were changed").isTrue();
    }

    @Test
    @DisplayName("every run asks for measurements, with the application's resources only when its project is approved")
    void monitoringRequests() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String without = finishedRun(ANNA, "parking-anna");
        assertThat(request(without).targetState()).isEqualTo(TargetState.NOT_SET_UP);
        setUp(ANNA, "parking-anna", PROJECT);
        String waiting = finishedRun(ANNA, "parking-anna");
        assertThat(request(waiting).targetState()).isEqualTo(TargetState.NOT_APPROVED);
        assertThat(infrastructure(ANNA, waiting).path("status").asString()).isEqualTo("NOT_APPROVED");
        approveProject(ADMIN, "parking-anna", PROJECT);
        String runId = queuedRun(ANNA, "parking-anna");
        assertThat(request(runId).targetState()).isEqualTo(TargetState.INCLUDED);

        monitoring.completeRequests();
        assertThat(request(runId).executions()).as("the run has not ended").isNull();
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("WAITING");
        String token = request(runId).token();
        finish(runId);
        monitoring.completeRequests();
        assertThat(request(runId).token()).isEqualTo(token);
        assertThat(request(runId).executions()).singleElement().satisfies(window -> {
            assertThat(window.executionId()).isEqualTo("trial");
            assertThat(window.timing().measuredTo()).isEqualTo("2026-12-20T10:03:30Z");
        });
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("a monitoring that cannot write its files stops neither a start nor a report")
    void brokenMonitoring() throws IOException {
        monitored();
        Files.createDirectories(data.monitoringRequests().getParent());
        Files.deleteIfExists(data.monitoringRequests());
        Files.writeString(data.monitoringRequests(), "a file where a folder should be");

        String runId = finishedRun(ANNA, "parking-anna");

        assertThat(get(ANNA, "/api/runs/" + runId + "/result").outcome()).isEqualTo("200");
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("NOT_RECORDED");
    }

    @Test
    @DisplayName("everybody who may read the report sees the measurements; only who has a role sees names")
    void namesArePrivate() throws IOException {
        withCarl();
        monitored();
        grant(ANNA, "parking-anna", BEN);
        String runId = queuedRun(BEN, "parking-anna");
        finish(runId);
        JsonFiles.write(data.generatorSamples(runId, "trial"), new GeneratorSamples(List.of(new GeneratorSample(
                Instant.parse("2026-12-20T10:00:35Z").toEpochMilli(), 12.5, null, 3.5, 90.0, 10L, 20L, 0L, 0L, 5L))));
        monitoring.completeRequests();
        collected(runId, null);
        assertThat(get(CARL, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(share(ANNA, runId, "SHARED").outcome()).isEqualTo("200");

        for (String person : List.of(ANNA, ADMIN, BEN)) {
            assertThat(infrastructure(person, runId).at("/resources/0/names/name").asString()).isEqualTo("private-service");
        }
        assertThat(get(BEN, "/api/runs/" + runId + "/evidence").outcome()).isEqualTo("403 FORBIDDEN");
        for (String person : List.of(CARL)) {
            Answer answer = get(person, "/api/runs/" + runId + "/infrastructure");
            assertThat(answer.text()).doesNotContain("private", "asia-southeast1", "gserviceaccount");
            JsonNode resource = answer.json().at("/resources/0");
            assertThat(resource.path("label").asString()).isEqualTo("Cloud Run service 1");
            assertThat(resource.at("/executions/0/metrics/0/highestMinute").asDouble()).isEqualTo(77.5);
            assertThat(resource.path("configurationChanged").asBoolean()).isTrue();
            assertThat(resource.at("/configurations/0/moment").asString()).isEqualTo("BEFORE_LOAD");
            assertThat(resource.at("/configurations/1/moment").asString()).isEqualTo("AFTER_LOAD");
            assertThat(answer.json().at("/executions/0/generator/0/second").asInt()).isEqualTo(5);
            assertThat(get(person, "/api/runs/" + runId + "/evidence").outcome()).isEqualTo("403 FORBIDDEN");
        }
        assertThat(infrastructure(ANNA, runId).path("collectable").asBoolean()).isTrue();
        assertThat(infrastructure(BEN, runId).path("collectable").asBoolean()).isFalse();
        assertThat(post(BEN, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(infrastructure(CARL, runId).path("collectable").asBoolean()).isFalse();
        assertThat(post(CARL, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("403 FORBIDDEN");
    }

    @Test
    @DisplayName("collecting again keeps the run and its verdict, and is refused while it works or without approval")
    void collectAgain() throws IOException {
        monitored();
        String runId = finishedRun(ANNA, "parking-anna");
        String path = "/api/runs/" + runId + "/infrastructure";
        byte[] result = Files.readAllBytes(data.result(runId));
        monitoring.completeRequests();
        assertThat(post(ANNA, path).outcome()).isEqualTo("409 ALREADY_COLLECTING");
        collected(runId, MissingReason.NO_PERMISSION);
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("UNAVAILABLE");
        String token = request(runId).token();

        assertThat(post(ANNA, path).outcome()).isEqualTo("202");
        assertThat(request(runId).token()).isNotEqualTo(token);
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("PENDING");
        collected(runId, null);
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("COLLECTED");

        delete(ADMIN, "/api/applications/parking-anna/monitoring/approval");
        assertThat(post(ANNA, path).outcome()).isEqualTo("409 PROJECT_NOT_APPROVED");
        assertThat(infrastructure(ANNA, runId).path("status").asString()).as("what is collected stays").isEqualTo("COLLECTED");
        assertThat(Files.readAllBytes(data.result(runId))).isEqualTo(result);
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/verdict").asString()).isEqualTo("PASS");
    }

    @Test
    @DisplayName("withdrawing the approval and turning the monitoring off stop collections that have begun")
    void withdrawApproval() throws IOException {
        monitored();
        String first = finishedRun(ANNA, "parking-anna");
        monitoring.completeRequests();
        String token = request(first).token();
        assertThat(delete(ANNA, "/api/applications/parking-anna/monitoring/approval").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(delete(ADMIN, "/api/applications/parking-anna/monitoring/approval").outcome()).isEqualTo("200");
        assertThat(request(first).targetState()).isEqualTo(TargetState.WITHDRAWN);
        assertThat(request(first).token()).isNotEqualTo(token);
        assertThat(infrastructure(ANNA, first).path("status").asString()).isEqualTo("WITHDRAWN");

        approveProject(ADMIN, "parking-anna", PROJECT);
        String second = finishedRun(ANNA, "parking-anna");
        assertThat(delete(ANNA, "/api/applications/parking-anna/monitoring").json().path("status").asString())
                .isEqualTo("NOT_SET_UP");
        assertThat(request(second).targetState()).isEqualTo(TargetState.NOT_SET_UP);
    }

    @Test
    @DisplayName("a deleted report loses its measurements, and nothing can ask for them again")
    void deletedReport() throws IOException {
        monitored();
        String runId = finishedRun(ANNA, "parking-anna");
        monitoring.completeRequests();
        collected(runId, null);
        assertThat(delete(ADMIN, "/api/runs/" + runId).outcome()).isEqualTo("204");

        assertThat(data.monitoringRequest(runId)).doesNotExist();
        assertThat(data.monitoringResult(runId)).doesNotExist();
        assertThat(post(ANNA, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("404 NOT_FOUND");
        monitoring.completeRequests();
        assertThat(data.monitoringRequest(runId)).doesNotExist();

        // A deletion that was interrupted after the run was marked.
        String other = finishedRun(ANNA, "parking-anna");
        JsonFiles.write(data.runOwnership(other), Map.of("owner", ANNA, "startedBy", ANNA, "startedAt", Instant.now(),
                "visibility", "PRIVATE", "deletedBy", ADMIN, "deletedAt", Instant.now()));
        monitoring.finishDeletions();
        assertThat(data.monitoringRequest(other)).doesNotExist();
    }

    /** A finished run whose raw files the VM has moved to Cloud Storage (decision 120), and what they were. */
    private Map<Path, String> moveRawFiles(String runId) throws IOException {
        Map<Path, String> files = Map.of(data.run(runId).resolve("executions/trial/records.txt"), "records of " + runId,
                data.run(runId).resolve("executions/trial/audit.json"), "{\"reservations\":[]}");
        files.forEach(JsonFiles::writeText);
        return files;
    }

    private void noteMoved(String runId, Map<Path, String> files, Instant keptUntil) {
        JsonFiles.write(data.archivedEvidence(runId), Map.of("generation", "1", "keptUntil", keptUntil, "files",
                files.keySet().stream().map(file -> data.run(runId).relativize(file).toString().replace('\\', '/'))
                        .map(path -> Map.of("path", path)).toList()));
    }

    /** Plays the VM: brings the files back as soon as somebody asks. */
    private CompletableFuture<Void> bringBack(String runId, Map<Path, String> files) {
        return CompletableFuture.runAsync(() -> {
            await().pollInterval(Duration.ofMillis(10)).until(() -> Files.exists(data.evidenceRequest(runId)));
            // Windows cannot replace a file that somebody waiting is reading at this moment. The VM runs on Linux, which can.
            await().pollInterval(Duration.ofMillis(10)).ignoreExceptions().until(() -> {
                noteMoved(runId, files, Instant.now().plus(Duration.ofDays(1)));
                return true;
            });
            files.forEach(JsonFiles::writeText);
        });
    }

    private Map<String, String> evidence(String person, String runId) throws IOException {
        var response = portal.get().uri("/api/runs/" + runId + "/evidence").header(IapTokenVerifier.HEADER, token(person))
                .exchange().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, String> entries = new TreeMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                entries.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }

    @Test
    @DisplayName("raw files in Cloud Storage change neither list, report and rights nor the content of the evidence")
    void movedEvidence() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        String runId = finishedRun(ANNA, "parking-anna");
        Map<Path, String> files = moveRawFiles(runId);
        Map<String, String> before = evidence(ANNA, runId);
        String list = get(ANNA, "/api/runs").text();
        String report = get(ANNA, "/api/runs/" + runId + "/result").text();
        noteMoved(runId, files, Instant.now());
        for (Path file : files.keySet()) {
            Files.delete(file);
        }

        assertThat(get(ANNA, "/api/runs").text()).isEqualTo(list);
        assertThat(get(ANNA, "/api/runs/" + runId + "/result").text()).isEqualTo(report);
        assertThat(get(BEN, "/api/runs/" + runId + "/evidence").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(share(ANNA, runId, "SHARED").outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/runs/" + runId + "/evidence").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(data.evidenceRequest(runId).getParent()).as("a refused person asks the VM for nothing").doesNotExist();

        bringBack(runId, files);
        assertThat(evidence(ANNA, runId)).isEqualTo(before).containsKeys("executions/trial/records.txt",
                "executions/trial/audit.json");
        assertThat(evidence(ADMIN, runId)).isEqualTo(before);
        assertThat(data.evidenceRequest(runId)).doesNotExist();
    }

    @Test
    @DisplayName("a report that is deleted while its raw files are awaited stays deleted, and the download ends")
    void deletedWhileAwaited() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        Map<Path, String> files = moveRawFiles(runId);
        noteMoved(runId, files, Instant.now());
        for (Path file : files.keySet()) {
            Files.delete(file);
        }
        CompletableFuture<Answer> download = CompletableFuture.supplyAsync(
                () -> get(ANNA, "/api/runs/" + runId + "/evidence"));
        await().pollInterval(Duration.ofMillis(10)).until(() -> Files.exists(data.evidenceRequest(runId)));

        assertThat(delete(ADMIN, "/api/runs/" + runId).outcome()).isEqualTo("204");

        assertThat(download.join().outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(data.run(runId)).doesNotExist();
        assertThat(data.evidenceRequest(runId)).doesNotExist();
        assertThat(data.archivedEvidence(runId)).as("the VM needs it to delete the copy").exists();
    }

    @Test
    @DisplayName("a run from before the monitoring says so, and cannot be collected without its load times")
    void olderRun() throws IOException {
        monitored();
        String runId = finishedRun(ANNA, "parking-anna");
        Files.delete(data.monitoringRequest(runId));
        assertThat(infrastructure(ANNA, runId).path("status").asString()).isEqualTo("NOT_RECORDED");
        assertThat(infrastructure(ANNA, runId).path("collectable").asBoolean()).isTrue();

        JsonFiles.writeText(data.result(runId), "{\"executions\":[{\"workload\":{\"id\":\"trial\"}}]}");
        assertThat(infrastructure(ANNA, runId).path("collectable").asBoolean()).isFalse();
        assertThat(infrastructure(ANNA, runId).at("/executions/0/timing").isNull()).isTrue();
        assertThat(post(ANNA, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("409 NO_LOAD_TIMES");
    }

    // Required monitoring and the official record (decision 108).

    private Answer officialStart(String person, String id) {
        return send(person, HttpMethod.POST, "/api/runs", Map.of("applicationId", id, "preset", "sustained"));
    }

    private JsonNode monitoringOf(String person) {
        return get(person, "/api/applications/parking-anna/monitoring").json();
    }

    private List<String> problems() {
        List<String> problems = new ArrayList<>();
        monitoringOf(ANNA).path("officialProblems").forEach(problem -> problems.add(problem.asString()));
        return problems;
    }

    /** The monitor's answer to the access check that the portal asked for, as of the given moment. */
    private void checked(Instant at, boolean readable, ProjectDiscovery discovery) {
        JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(Instant.now(), null));
        if (!data.accessCheckRequest("parking-anna").toFile().exists()) {
            assertThat(post(ANNA, "/api/applications/parking-anna/monitoring/check").outcome()).isEqualTo("200");
        }
        AccessCheckRequest asked = JsonFiles.read(data.accessCheckRequest("parking-anna"), AccessCheckRequest.class);
        List<ResourceAccess> entries = asked.target().resources().stream().map(resource ->
                new ResourceAccess(resource, readable ? null : MissingReason.NO_PERMISSION, null)).toList();
        JsonFiles.write(data.accessCheckResult("parking-anna"),
                new AccessCheckResult(asked.token(), at, entries, discovery));
    }

    private static final MonitoredResource SERVICE =
            new MonitoredResource(ResourceType.CLOUD_RUN, "private-service", "asia-southeast1");
    private static final MonitoredResource OTHER =
            new MonitoredResource(ResourceType.CLOUD_RUN, "other-service", "asia-southeast1");
    private static final MonitoredResource DATABASE = new MonitoredResource(ResourceType.CLOUD_SQL, "private-db", null);
    private static final MonitoredResource CACHE =
            new MonitoredResource(ResourceType.REDIS, "private-cache", "asia-southeast1");

    private static final String NO_OTHER =
            "Confirm that no other Cloud Run service or Cloud SQL instance serves the application";

    private Answer saveResources(String person, MonitoredResource... resources) {
        return send(person, HttpMethod.PUT, "/api/applications/parking-anna/monitoring", Map.of("projectId", PROJECT,
                "resources", Stream.of(resources).map(resource -> resource.region() == null
                        ? Map.of("type", resource.type(), "name", resource.name())
                        : Map.of("type", resource.type(), "name", resource.name(), "region", resource.region())).toList()));
    }

    private void confirm() {
        assertThat(post(ANNA, "/api/applications/parking-anna/monitoring/confirmation").outcome()).isEqualTo("200");
    }

    /** The monitor's answer with a problem for one resource, such as a permission that is missing. */
    private void checkedWith(MonitoredResource unreadable, MissingReason configuration, MissingReason metrics,
            ProjectDiscovery discovery) {
        checked(Instant.now(), true, discovery);
        AccessCheckResult answer = JsonFiles.read(data.accessCheckResult("parking-anna"), AccessCheckResult.class);
        JsonFiles.write(data.accessCheckResult("parking-anna"), new AccessCheckResult(answer.token(), answer.checkedAt(),
                answer.resources().stream().map(entry -> entry.resource().equals(unreadable)
                        ? new ResourceAccess(unreadable, configuration, metrics) : entry).toList(), discovery));
    }

    private String component(ResourceType type) {
        for (JsonNode component : monitoringOf(ANNA).path("components")) {
            if (component.path("type").asString().equals(type.name())) {
                return component.path("state").asString();
            }
        }
        throw new AssertionError("no component " + type);
    }

    private JsonNode readiness(String person, String preset) {
        Answer answer = get(person, "/api/runs/readiness?applicationId=parking-anna&preset=" + preset);
        assertThat(answer.outcome()).as(answer.text()).isEqualTo("200");
        return answer.json();
    }

    /** Every condition as "KIND STATE". */
    private static List<String> conditions(JsonNode readiness) {
        List<String> conditions = new ArrayList<>();
        readiness.path("conditions").forEach(condition -> conditions.add(
                condition.path("kind").asString() + " " + condition.path("state").asString()));
        return conditions;
    }

    private static JsonNode condition(JsonNode readiness, String kind) {
        for (JsonNode condition : readiness.path("conditions")) {
            if (condition.path("kind").asString().equals(kind)) {
                return condition;
            }
        }
        throw new AssertionError("no condition " + kind + " in " + readiness);
    }

    private void workerSeen(Instant at) {
        JsonFiles.write(data.heartbeat(), new Heartbeat(at, null));
    }

    private static ProjectDiscovery found(MonitoredResource... resources) {
        return new ProjectDiscovery(List.of(resources), List.of(), Map.of());
    }

    /** Monitored, on Google Cloud, checked, with nothing unnamed, and confirmed: an official run may start. */
    private void readyForOfficialRuns() {
        monitored();
        assertThat(saveResources(ANNA, SERVICE, DATABASE).outcome()).isEqualTo("200");
        assertThat(hosting(ANNA, "parking-anna", "GOOGLE_CLOUD").outcome()).isEqualTo("200");
        checked(Instant.now(), true, found(SERVICE, DATABASE));
        confirm();
        assertThat(problems()).isEmpty();
    }

    private String audit() throws IOException {
        try (Stream<Path> files = Files.list(directory.resolve("data/audit"))) {
            return Files.readString(files.findFirst().orElseThrow());
        }
    }

    /** What the worker leaves behind for a finished official run, with its load as long ago as given. */
    private void finishOfficial(String runId, Verdict verdict, Duration ago) {
        Instant start = Instant.now().minus(ago);
        JsonNode request = JsonFiles.read(data.request(runId), JsonNode.class);
        JsonFiles.write(data.runSpec(runId), Map.of("createdAt", request.path("requestedAt"), "preset", "sustained",
                "configuration", request.path("configuration"),
                "workloads", List.of(Map.of("id", "sustained-1", "type", "SUSTAINED"))));
        JsonFiles.writeText(data.result(runId), """
                { "runId": "%s", "preset": "sustained", "verdict": "%s", "executions": [ {
                  "workload": { "id": "sustained-1", "type": "SUSTAINED" },
                  "timing": { "loadStartedAt": "%s", "measuredFrom": "%s", "measuredTo": "%s", "loadEndedAt": "%s" } } ] }
                """.formatted(runId, verdict, start, start.plusSeconds(3), start.plusSeconds(183),
                start.plusSeconds(185)));
        JsonFiles.write(data.generatorSamples(runId, "sustained-1"), new GeneratorSamples(List.of(new GeneratorSample(
                start.plusSeconds(10).toEpochMilli(), 12.5, null, 3.5, 90.0, 10L, 20L, 0L, 0L, 5L))));
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, RunState.FINISHED,
                RunStage.PUBLISH, null, 1, 1, Instant.now(), verdict, null));
        try {
            Files.delete(data.request(runId));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the monitor writes: every minute of the measured load, unless one is missing, and both snapshots. */
    private void collectedOfficial(String runId, boolean minuteMissing, Instant updatedAt) {
        MonitoringRequest request = request(runId);
        LoadTiming timing = request.executions().getFirst().timing();
        List<Snapshot> snapshots = List.of(new Snapshot(timing.loadStartedAt().minusSeconds(30), null, List.of()),
                new Snapshot(timing.loadEndedAt().plusSeconds(30), null, List.of()));
        Metric cpu = new Metric("cpu", "CPU per instance, mean", MetricGroup.CPU, "%", "cpu", MetricKind.OBSERVED, true,
                MetricAggregation.AVERAGE, 41.5, 77.5, List.of(new Metric.Point(30, 0.0),
                new Metric.Point(90, minuteMissing ? null : 50.0), new Metric.Point(150, 77.5)), null);
        List<ExecutionMetrics> executions = List.of(new ExecutionMetrics("sustained-1", List.of(cpu)));
        JsonFiles.write(data.monitoringResult(runId), new MonitoringResult("1", runId, request.token(), 1, null, true,
                updatedAt, List.of(new ResourceResult("cloud-run-1", ResourceType.CLOUD_RUN, PROJECT,
                        "private-service", "asia-southeast1", snapshots, null, executions),
                new ResourceResult("kronos-vm", ResourceType.KRONOS_VM, null, null, null, snapshots, null,
                        executions))));
    }

    @Test
    @DisplayName("who manages the application says where it runs; a confirmation counts only for the settings it saw")
    void hostingAndConfirmation() throws IOException {
        withCarl();
        monitored();
        grant(ANNA, "parking-anna", BEN, "RUNNER");
        String path = "/api/applications/parking-anna/monitoring";
        assertThat(problems()).singleElement().asString().startsWith("Say where the application runs. On Google Cloud");
        assertThat(post(ANNA, path + "/confirmation").outcome()).isEqualTo("409 NOT_GOOGLE_CLOUD");
        assertThat(hosting(BEN, "parking-anna", "GOOGLE_CLOUD").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(send(ANNA, HttpMethod.PUT, path + "/hosting", Map.of("where", "GOOGLE_CLOUD", "notPart",
                List.of(Map.of("type", "KRONOS_VM", "name", "vm")))).outcome()).isEqualTo("422 INVALID_HOSTING");
        assertThat(send(ANNA, HttpMethod.PUT, path + "/hosting", Map.of("where", "GOOGLE_CLOUD", "notPart",
                List.of(Map.of("type", "CLOUD_RUN", "name", "private-service", "region", "asia-southeast1"))))
                .outcome()).as("named and not part at once").isEqualTo("422 INVALID_HOSTING");
        Map<String, Object> other = Map.of("type", "CLOUD_RUN", "name", "other-service", "region", "asia-southeast1");
        assertThat(send(ANNA, HttpMethod.PUT, path + "/hosting", Map.of("where", "GOOGLE_CLOUD", "notPart",
                List.of(other, other))).outcome()).isEqualTo("422 INVALID_HOSTING");

        saveResources(ANNA, SERVICE, DATABASE);
        assertThat(hosting(ANNA, "parking-anna", "GOOGLE_CLOUD").outcome()).isEqualTo("200");
        checked(Instant.now(), true, found(SERVICE, OTHER, DATABASE));
        assertThat(monitoringOf(ANNA).at("/unnamed/0/name").asString()).isEqualTo("other-service");
        assertThat(problems()).containsExactly("Cloud Run service other-service (asia-southeast1) is in the project, but "
                + "neither named nor marked as not part of this application", NO_OTHER);

        assertThat(send(ANNA, HttpMethod.PUT, path + "/hosting", Map.of("where", "GOOGLE_CLOUD", "notPart",
                List.of(other))).outcome()).isEqualTo("200");
        assertThat(post(ANNA, path + "/confirmation").json().path("confirmed").asBoolean()).isTrue();
        assertThat(problems()).isEmpty();
        assertThat(monitoringOf(ADMIN).path("confirmedBy").asString()).isEqualTo(ANNA);

        assertThat(send(ANNA, HttpMethod.PUT, path + "/hosting", Map.of("where", "GOOGLE_CLOUD")).json()
                .path("confirmed").asBoolean()).as("not part changed").isFalse();
        send(ANNA, HttpMethod.PUT, path + "/hosting", Map.of("where", "GOOGLE_CLOUD", "notPart", List.of(other)));
        assertThat(monitoringOf(ANNA).path("confirmed").asBoolean()).as("the same settings again").isTrue();
        saveResources(ANNA, SERVICE, DATABASE, CACHE);
        assertThat(monitoringOf(ANNA).path("confirmed").asBoolean()).as("Redis is optional").isTrue();
        saveResources(ANNA, SERVICE, new MonitoredResource(ResourceType.CLOUD_SQL, "another-db", null));
        assertThat(monitoringOf(ANNA).path("confirmed").asBoolean()).as("the database changed").isFalse();
        assertThat(problems()).contains("Check the access", NO_OTHER);
        assertThat(audit()).contains("\"action\":\"HOSTING_CHANGED\"", "\"action\":\"INFRASTRUCTURE_CONFIRMED\"",
                "\"actor\":\"" + ANNA + "\"");
    }

    @Test
    @DisplayName("only an administrator confirms that an application runs outside Google Cloud, and a change undoes it")
    void outsideGoogleCloud() throws IOException {
        monitored();
        String path = "/api/applications/parking-anna/monitoring/outside-approval";
        assertThat(hosting(ANNA, "parking-anna", "OUTSIDE_GOOGLE_CLOUD").outcome()).isEqualTo("200");
        assertThat(problems()).containsExactly(
                "An administrator has to confirm that the application runs outside Google Cloud");
        assertThat(send(ANNA, HttpMethod.PUT, path, null).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(officialStart(ANNA, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");

        assertThat(send(ADMIN, HttpMethod.PUT, path, null).json().path("outsideApprovedBy").asString()).isEqualTo(ADMIN);
        assertThat(problems()).isEmpty();
        Answer started = officialStart(ANNA, "parking-anna");
        assertThat(started.outcome()).as(started.text()).isEqualTo("202");
        String runId = started.json().at("/run/runId").asString();
        assertThat(JsonFiles.read(data.request(runId), JsonNode.class).has("evidence")).isFalse();
        assertThat(request(runId).evidenceRequired()).isFalse();
        assertThat(JsonFiles.read(data.runOwnership(runId), JsonNode.class).at("/evidence/basis").asString())
                .isEqualTo("OUTSIDE_GOOGLE_CLOUD");

        hosting(ANNA, "parking-anna", "GOOGLE_CLOUD");
        hosting(ANNA, "parking-anna", "OUTSIDE_GOOGLE_CLOUD");
        assertThat(monitoringOf(ANNA).path("outsideApprovedBy").isNull()).as("a change of place undoes it").isTrue();
        send(ADMIN, HttpMethod.PUT, path, null);
        assertThat(delete(ANNA, path).outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(delete(ADMIN, path).json().path("outsideApprovedBy").isNull()).isTrue();
        assertThat(audit()).contains("OUTSIDE_GOOGLE_CLOUD_APPROVED", "OUTSIDE_GOOGLE_CLOUD_WITHDRAWN");
    }

    @Test
    @DisplayName("an official run without ready monitoring is refused before anything exists; trials are not affected")
    void preflight() throws IOException {
        monitored();
        hosting(ANNA, "parking-anna", "GOOGLE_CLOUD");
        Answer refused = officialStart(ANNA, "parking-anna");
        assertThat(refused.outcome()).isEqualTo("409 MONITORING_NOT_READY");
        assertThat(refused.json().path("message").asString()).contains("Check the access", "Trial and custom");
        assertThat(data.runs()).satisfiesAnyOf(runs -> assertThat(runs).doesNotExist(),
                runs -> assertThat(runs).isEmptyDirectory());
        assertThat(data.requests()).satisfiesAnyOf(requests -> assertThat(requests).doesNotExist(),
                requests -> assertThat(requests).isEmptyDirectory());
        assertThat(data.runOwnerships()).satisfiesAnyOf(owners -> assertThat(owners).doesNotExist(),
                owners -> assertThat(owners).isEmptyDirectory());

        String trial = queuedRun(ANNA, "parking-anna");
        assertThat(JsonFiles.read(data.request(trial), JsonNode.class).has("evidence")).isFalse();
        assertThat(request(trial).evidenceRequired()).isFalse();
        finish(trial);

        saveResources(ANNA, SERVICE, DATABASE);
        checked(Instant.now(), true, found(SERVICE, DATABASE));
        confirm();
        Answer started = officialStart(ANNA, "parking-anna");
        assertThat(started.outcome()).as(started.text()).isEqualTo("202");
        String runId = started.json().at("/run/runId").asString();
        assertThat(JsonFiles.read(data.request(runId), RunRequest.class).evidenceRequired()).isTrue();
        assertThat(request(runId).evidenceRequired()).isTrue();
        assertThat(request(runId).targetState()).isEqualTo(TargetState.INCLUDED);
        assertThat(JsonFiles.read(data.runOwnership(runId), JsonNode.class).at("/evidence/basis").asString())
                .isEqualTo("GOOGLE_CLOUD");
    }

    @Test
    @DisplayName("everything required that serves the application has to be named, readable, checked lately and monitored")
    void readinessProblems() {
        readyForOfficialRuns();
        checked(Instant.now(), true, new ProjectDiscovery(List.of(SERVICE, DATABASE),
                List.of(new DatabaseLink("private-service", PROJECT, "private-db"),
                        new DatabaseLink("private-service", PROJECT, "second-db"),
                        new DatabaseLink("private-service", "foreign-project-1", "foreign-db")),
                Map.of(ResourceType.CLOUD_RUN, MissingReason.NO_PERMISSION)));
        assertThat(problems()).containsExactly(
                "Kronos has no permission to list every Cloud Run service of the project. Give it the role "
                        + "roles/run.viewer, then check again",
                "Cloud Run service private-service connects to Cloud SQL instance second-db, which is not named",
                "Cloud Run service private-service connects to Cloud SQL instance foreign-db in another project. "
                        + "Kronos reads one project per application, so official benchmarks of it are not possible yet");
        assertThat(component(ResourceType.CLOUD_RUN)).isEqualTo("ACCESS_DENIED");
        assertThat(component(ResourceType.CLOUD_SQL)).isEqualTo("MISCONFIGURED");
        assertThat(officialStart(ANNA, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");

        checked(Instant.now().minus(Duration.ofMinutes(61)), true, found(SERVICE, DATABASE));
        assertThat(problems()).containsExactly(
                "The last access check is older than 60 minutes. Check the access again");
        assertThat(component(ResourceType.CLOUD_SQL)).isEqualTo("NOT_CHECKED");
        checked(Instant.now(), true, null);
        assertThat(problems()).containsExactly("Check the access again: the last check is from an older Kronos");

        checked(Instant.now(), true, found(SERVICE, DATABASE));
        JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(Instant.now().minus(Duration.ofMinutes(6)), null));
        assertThat(problems()).containsExactly("The monitor of Kronos is not running. Ask an administrator");
        assertThat(officialStart(ANNA, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");

        JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(Instant.now(), null));
        hosting(ANNA, "parking-anna", "GOOGLE_CLOUD_UNSUPPORTED");
        assertThat(send(ANNA, HttpMethod.PUT, "/api/applications/parking-anna/monitoring/hosting",
                Map.of("where", "GOOGLE_CLOUD_UNSUPPORTED", "platform", "GKE")).outcome()).isEqualTo("200");
        assertThat(problems()).containsExactly(
                "Official monitoring is not supported for GKE yet. Trial and custom benchmarks are possible");
        assertThat(officialStart(ANNA, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");
        assertThat(queuedRun(ANNA, "parking-anna")).isNotBlank();
    }

    @Test
    @DisplayName("only who manages the application reads the names of resources that are not part of it, also at the start")
    void namesOfOtherResources() {
        readyForOfficialRuns();
        grant(ANNA, "parking-anna", BEN, "RUNNER");
        MonitoredResource otherDatabase = new MonitoredResource(ResourceType.CLOUD_SQL, "payroll-db", null);
        checked(Instant.now(), true, new ProjectDiscovery(List.of(SERVICE, OTHER, DATABASE, otherDatabase),
                List.of(new DatabaseLink("private-service", PROJECT, "second-db"),
                        new DatabaseLink("private-service", PROJECT, "third-db"),
                        new DatabaseLink("private-service", "foreign-project-1", "foreign-db")), Map.of()));
        String[] others = {"other-service", "payroll-db", "second-db", "third-db", "foreign-db"};

        JsonNode runner = readiness(BEN, "sustained");
        assertThat(runner.toString()).doesNotContain(others).doesNotContain("foreign-project-1");
        assertThat(condition(runner, "CLOUD_RUN").path("who").asString()).isEqualTo("OWNER");
        assertThat(condition(runner, "CLOUD_RUN").path("details").toString()).isEqualTo("[\"At least one Cloud Run "
                + "service of the project is neither named nor marked as not part of this application. Its owner sees "
                + "which one in the infrastructure monitoring\"]");
        assertThat(condition(runner, "CLOUD_SQL").path("details").toString()).as("each reason once").isEqualTo(
                "[\"Cloud Run service private-service connects to a Cloud SQL instance, which is not named\","
                        + "\"Cloud Run service private-service connects to a Cloud SQL instance in another project. "
                        + "Kronos reads one project per application, so official benchmarks of it are not possible yet\","
                        + "\"At least one Cloud SQL instance of the project is neither named nor marked as not part of "
                        + "this application. Its owner sees which one in the infrastructure monitoring\"]");
        Answer refused = officialStart(BEN, "parking-anna");
        assertThat(refused.outcome()).isEqualTo("409 MONITORING_NOT_READY");
        assertThat(refused.text()).doesNotContain(others).contains("At least one Cloud Run service of the project");

        for (String manager : List.of(ANNA, ADMIN)) {
            assertThat(readiness(manager, "sustained").toString()).as(manager).contains(others);
            assertThat(officialStart(manager, "parking-anna").text()).as(manager).contains(others);
        }

        checkedWith(DATABASE, MissingReason.NO_PERMISSION, null, found(SERVICE, DATABASE));
        assertThat(condition(readiness(BEN, "sustained"), "CLOUD_SQL").toString())
                .as("the application's own resources keep their names").contains("private-db", "roles/cloudsql.viewer");
    }

    @Test
    @DisplayName("without Cloud Run or without Cloud SQL no official run starts, and each one says what to correct")
    void requiredKinds() {
        readyForOfficialRuns();
        saveResources(ANNA, SERVICE);
        checked(Instant.now(), true, found(SERVICE, DATABASE));
        confirm();
        assertThat(problems()).containsExactly("Name at least one Cloud SQL instance: the database of the application",
                "Cloud SQL instance private-db is in the project, but neither named nor marked as not part of this "
                        + "application");
        assertThat(component(ResourceType.CLOUD_SQL)).isEqualTo("NOT_CONFIGURED");
        assertThat(officialStart(ANNA, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");

        saveResources(ANNA, DATABASE);
        checked(Instant.now(), true, found(DATABASE));
        confirm();
        assertThat(problems())
                .containsExactly("Name at least one Cloud Run service: the compute that serves the application");
        assertThat(officialStart(ANNA, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");

        saveResources(ANNA, SERVICE, DATABASE);
        confirm();
        Map<MissingReason, String> states = Map.of(MissingReason.NO_PERMISSION, "ACCESS_DENIED",
                MissingReason.NOT_FOUND, "MISCONFIGURED", MissingReason.API_DISABLED, "UNAVAILABLE",
                MissingReason.ERROR, "UNAVAILABLE");
        states.forEach((reason, state) -> {
            checkedWith(DATABASE, reason, null, found(SERVICE, DATABASE));
            assertThat(component(ResourceType.CLOUD_SQL)).as(reason.name()).isEqualTo(state);
            assertThat(problems()).as(reason.name()).singleElement().asString().contains("private-db");
            assertThat(officialStart(ANNA, "parking-anna").outcome()).as(reason.name())
                    .isEqualTo("409 MONITORING_NOT_READY");
        });
        checkedWith(DATABASE, null, MissingReason.NO_PERMISSION, found(SERVICE, DATABASE));
        assertThat(problems()).containsExactly("Kronos has no permission to read the measurements of Cloud SQL instance "
                + "private-db. Give it the role roles/monitoring.viewer, then check again");
    }

    @Test
    @DisplayName("Redis never stops an official run: not named, found, not listed, denied, wrong or without its API")
    void redisIsOptional() throws IOException {
        readyForOfficialRuns();
        assertThat(component(ResourceType.REDIS)).isEqualTo("NOT_CONFIGURED");
        assertThat(condition(readiness(ANNA, "sustained"), "REDIS").path("state").asString()).isEqualTo("OPTIONAL");

        // An older monitor still lists Redis, or says why it cannot.
        checked(Instant.now(), true, found(SERVICE, DATABASE, CACHE));
        assertThat(problems()).as("found and not named").isEmpty();
        assertThat(monitoringOf(ANNA).path("unnamed").isEmpty()).isTrue();
        for (MissingReason reason : MissingReason.values()) {
            checked(Instant.now(), true, new ProjectDiscovery(List.of(SERVICE, DATABASE), List.of(),
                    Map.of(ResourceType.REDIS, reason)));
            assertThat(problems()).as("not listed: " + reason).isEmpty();
        }

        saveResources(ANNA, SERVICE, DATABASE, CACHE);
        assertThat(problems()).as("a changed setting is checked, but not confirmed again")
                .containsExactly("Check the access");
        for (MissingReason reason : List.of(MissingReason.NO_PERMISSION, MissingReason.NOT_FOUND,
                MissingReason.API_DISABLED, MissingReason.ERROR)) {
            checkedWith(CACHE, reason, reason, found(SERVICE, DATABASE));
            JsonNode readiness = readiness(ANNA, "sustained");
            assertThat(readiness.path("ready").asBoolean()).as(reason.name()).isTrue();
            JsonNode warning = condition(readiness, "REDIS");
            assertThat(warning.path("state").asString()).as(reason.name()).isEqualTo("WARNING");
            assertThat(warning.at("/details/0").asString()).contains("private-cache");
            assertThat(warning.at("/details/1").asString()).contains("can start without it");
            assertThat(problems()).as(reason.name()).isEmpty();
        }
        Answer started = officialStart(ANNA, "parking-anna");
        assertThat(started.outcome()).as(started.text()).isEqualTo("202");
        String runId = started.json().at("/run/runId").asString();
        assertThat(request(runId).target().resources()).as("it is asked for all the same").contains(CACHE);
        assertThat(request(runId).evidenceRequired()).isTrue();
    }

    @Test
    @DisplayName("settings from before, with Redis marked and said to be unused, are still confirmed")
    void olderHosting() {
        readyForOfficialRuns();
        JsonNode stored = JsonFiles.read(data.hosting("parking-anna"), JsonNode.class);
        ObjectNode older = (ObjectNode) stored.deepCopy();
        ObjectNode redis = older.putArray("notPart").addObject().put("type", "REDIS").put("name", "old-cache")
                .put("region", "asia-southeast1");
        ObjectNode confirmation = (ObjectNode) older.path("confirmation");
        confirmation.putArray("notPart").add(redis.deepCopy());
        confirmation.putArray("notUsed").add("REDIS");
        JsonFiles.write(data.hosting("parking-anna"), older);

        assertThat(monitoringOf(ANNA).path("confirmed").asBoolean()).isTrue();
        assertThat(monitoringOf(ANNA).path("notPart").isEmpty()).isTrue();
        assertThat(problems()).isEmpty();
    }

    @Test
    @DisplayName("the readiness names every reason at once, also to a runner, and says who can change it")
    void readinessOfAStart() throws IOException {
        withCarl();
        monitored();
        grant(ANNA, "parking-anna", BEN, "RUNNER");
        workerSeen(Instant.now().minus(Duration.ofHours(1)));
        JsonNode undecided = readiness(ANNA, "sustained");
        assertThat(undecided.path("ready").asBoolean()).isFalse();
        assertThat(conditions(undecided)).containsExactly("ROLE READY", "CONFIGURATION READY", "PRICE READY", "KEY READY",
                "TARGET READY", "HOSTING MISSING", "KRONOS INVALID");

        delete(ANNA, "/api/applications/parking-anna/monitoring");
        hosting(ANNA, "parking-anna", "GOOGLE_CLOUD");
        JsonNode nothing = readiness(BEN, "sustained");
        assertThat(conditions(nothing)).as("everything that is missing, not only the first").contains("PROJECT MISSING",
                "CLOUD_RUN MISSING", "CLOUD_SQL MISSING", "ACCESS_CHECK MISSING", "CONFIRMATION MISSING",
                "MONITOR INVALID", "REDIS OPTIONAL");
        assertThat(condition(nothing, "CLOUD_SQL").path("who").asString()).as("for a runner").isEqualTo("OWNER");
        assertThat(condition(nothing, "MONITOR").path("who").asString()).isEqualTo("ADMINISTRATOR");
        assertThat(condition(readiness(ANNA, "sustained"), "CLOUD_SQL").path("who").asString()).isEqualTo("YOU");
        assertThat(condition(readiness(ADMIN, "sustained"), "MONITOR").path("who").asString()).isEqualTo("YOU");

        assertThat(conditions(readiness(BEN, "trial"))).as("a trial needs no monitoring").containsExactly("ROLE READY",
                "CONFIGURATION READY", "KEY READY", "TARGET READY", "KRONOS INVALID");
        assertThat(startRun(BEN, "parking-anna").outcome()).isEqualTo("409 NO_WORKER");
        workerSeen(Instant.now());
        assertThat(readiness(BEN, "trial").path("ready").asBoolean()).isTrue();
        assertThat(readiness(BEN, "custom").path("ready").asBoolean()).isTrue();

        assertThat(get(CARL, "/api/runs/readiness?applicationId=parking-anna&preset=trial").outcome())
                .isEqualTo("404 NOT_FOUND");
        grant(ANNA, "parking-anna", CARL, "VIEWER");
        JsonNode viewer = condition(readiness(CARL, "trial"), "ROLE");
        assertThat(viewer.path("state").asString()).isEqualTo("INVALID");
        assertThat(viewer.path("who").asString()).isEqualTo("OWNER");
        assertThat(conditions(readiness(CARL, "sustained")))
                .as("who may not start learns nothing about the setup or the Google project")
                .containsExactly("ROLE INVALID");
        assertThat(get(ANNA, "/api/runs/readiness?applicationId=parking-anna&preset=nonsense").outcome())
                .isEqualTo("422 INVALID_OPTIONS");
    }

    private static final String CHECK_AGAIN = "/api/runs/readiness?applicationId=parking-anna&preset=";

    private JsonNode checkAgain(String person, String preset) {
        Answer answer = post(person, CHECK_AGAIN + preset);
        assertThat(answer.outcome()).as(answer.text()).isEqualTo("200");
        return answer.json();
    }

    /** Which check the monitor was asked for last. A new request has a new token. */
    private String checkAsked() {
        return JsonFiles.read(data.accessCheckRequest("parking-anna"), AccessCheckRequest.class).token();
    }

    /** What stops the start, as "KIND STATE". */
    private static List<String> blocking(JsonNode readiness) {
        return conditions(readiness).stream().filter(condition -> condition.matches(".* (MISSING|INVALID|WAITING)"))
                .toList();
    }

    /** The application of Anna, ready for official runs, with Ben as a runner and Carl as a viewer. */
    private void sharedAndReady() throws IOException {
        withCarl();
        readyForOfficialRuns();
        grant(ANNA, "parking-anna", BEN, "RUNNER");
        grant(ANNA, "parking-anna", CARL, "VIEWER");
        workerSeen(Instant.now());
    }

    @Test
    @DisplayName("a runner has an expired access check renewed; reading the readiness never asks Google")
    void expiredCheck() throws IOException {
        sharedAndReady();
        String first = checkAsked();
        JsonNode valid = readiness(BEN, "sustained");
        assertThat(valid.path("ready").asBoolean()).isTrue();
        assertThat(valid.at("/accessCheck/needed").asBoolean()).isFalse();
        assertThat(valid.at("/accessCheck/validForSeconds").asLong()).isBetween(3_500L, 3_600L);
        assertThat(checkAgain(BEN, "sustained").path("ready").asBoolean()).isTrue();
        assertThat(checkAsked()).as("a good answer is used for as long as it counts").isEqualTo(first);

        checked(Instant.now().minus(Duration.ofMinutes(61)), true, found(SERVICE, DATABASE));
        JsonNode expired = readiness(BEN, "sustained");
        assertThat(blocking(expired)).as("one cause is said once").containsExactly("ACCESS_CHECK INVALID");
        assertThat(expired.at("/accessCheck/needed").asBoolean()).isTrue();
        assertThat(post(CARL, CHECK_AGAIN + "sustained").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(readiness(CARL, "sustained").path("accessCheck").isNull()).isTrue();
        assertThat(readiness(BEN, "trial").path("accessCheck").isNull()).as("a trial needs no check").isTrue();
        checkAgain(BEN, "trial");
        assertThat(checkAsked()).as("neither reading, nor a viewer, nor a trial").isEqualTo(first);

        JsonNode renewed = checkAgain(BEN, "sustained");
        assertThat(blocking(renewed)).containsExactly("ACCESS_CHECK WAITING");
        assertThat(condition(renewed, "ACCESS_CHECK").path("who").isNull()).as("nobody has to act").isTrue();
        assertThat(renewed.at("/accessCheck/needed").asBoolean()).isFalse();
        assertThat(checkAsked()).isNotEqualTo(first);
        assertThat(officialStart(BEN, "parking-anna").outcome()).isEqualTo("409 MONITORING_NOT_READY");

        checked(Instant.now(), true, found(SERVICE, DATABASE));
        assertThat(readiness(BEN, "sustained").path("ready").asBoolean()).isTrue();
        assertThat(monitoringOf(ANNA).path("confirmed").asBoolean()).as("the owner's confirmation stays").isTrue();
        assertThat(get(BEN, "/api/applications/parking-anna/monitoring").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(officialStart(BEN, "parking-anna").outcome()).isEqualTo("202");
    }

    @Test
    @DisplayName("several people at once cause one access check")
    void oneCheckForEverybody() throws Exception {
        sharedAndReady();
        checked(Instant.now().minus(Duration.ofMinutes(61)), true, found(SERVICE, DATABASE));
        String expired = checkAsked();
        try (ExecutorService people = Executors.newFixedThreadPool(12)) {
            List<Callable<String>> clicks = IntStream.range(0, 12).<Callable<String>>mapToObj(index -> () -> {
                checkAgain(List.of(ANNA, BEN, ADMIN).get(index % 3), "sustained");
                return checkAsked();
            }).toList();
            Set<String> asked = new HashSet<>();
            for (Future<String> click : people.invokeAll(clicks)) {
                asked.add(click.get());
            }
            assertThat(asked).hasSize(1).doesNotContain(expired);
        }
    }

    @Test
    @DisplayName("a failed access check is repeated only when somebody asks, and not right after the failure")
    void failedCheck() throws IOException {
        sharedAndReady();
        checkedWith(DATABASE, MissingReason.NO_PERMISSION, null, found(SERVICE, DATABASE));
        String first = checkAsked();
        JsonNode failed = readiness(BEN, "sustained");
        assertThat(blocking(failed)).containsExactly("CLOUD_SQL INVALID");
        assertThat(failed.at("/accessCheck/needed").asBoolean()).as("nothing repeats it by itself").isFalse();
        assertThat(blocking(checkAgain(BEN, "sustained"))).containsExactly("CLOUD_SQL INVALID");
        assertThat(checkAsked()).as("right after the failure").isEqualTo(first);

        AccessCheckResult last = JsonFiles.read(data.accessCheckResult("parking-anna"), AccessCheckResult.class);
        JsonFiles.write(data.accessCheckResult("parking-anna"), new AccessCheckResult(last.token(),
                last.checkedAt().minusSeconds(31), last.resources(), last.discovery()));
        assertThat(blocking(checkAgain(BEN, "sustained"))).containsExactly("ACCESS_CHECK WAITING");
        assertThat(checkAsked()).isNotEqualTo(first);
    }

    @Test
    @DisplayName("changed settings need a new check, a late answer for the old ones never counts, and nothing unapproved is read")
    void checkOfChangedSettings() throws IOException {
        sharedAndReady();
        checked(Instant.now().minus(Duration.ofMinutes(61)), true, found(SERVICE, DATABASE));
        checkAgain(BEN, "sustained");
        String asked = checkAsked();
        saveResources(ANNA, SERVICE, new MonitoredResource(ResourceType.CLOUD_SQL, "another-db", null));
        JsonFiles.write(data.accessCheckResult("parking-anna"), new AccessCheckResult(asked, Instant.now(),
                List.of(new ResourceAccess(SERVICE, null, null)), found(SERVICE)));
        JsonNode changed = readiness(BEN, "sustained");
        assertThat(blocking(changed)).as("what somebody has to do stays visible")
                .containsExactly("ACCESS_CHECK MISSING", "CONFIRMATION MISSING");
        assertThat(changed.at("/accessCheck/needed").asBoolean()).isTrue();
        assertThat(blocking(checkAgain(BEN, "sustained")))
                .containsExactly("ACCESS_CHECK WAITING", "CONFIRMATION MISSING");
        assertThat(JsonFiles.read(data.accessCheckRequest("parking-anna"), AccessCheckRequest.class).target().resources())
                .extracting(MonitoredResource::name).contains("another-db");

        checked(Instant.now().minus(Duration.ofMinutes(61)), true, found(SERVICE, DATABASE));
        String before = checkAsked();
        JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(Instant.now().minus(Duration.ofMinutes(6)), null));
        assertThat(checkAgain(BEN, "sustained").at("/accessCheck/needed").asBoolean()).as("no monitor").isFalse();
        assertThat(checkAsked()).isEqualTo(before);

        JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(Instant.now(), null));
        delete(ADMIN, "/api/applications/parking-anna/monitoring/approval");
        assertThat(checkAgain(BEN, "sustained").at("/accessCheck/needed").asBoolean()).as("not approved").isFalse();
        assertThat(data.accessCheckRequest("parking-anna")).doesNotExist();

        hosting(ANNA, "parking-anna", "OUTSIDE_GOOGLE_CLOUD");
        assertThat(checkAgain(BEN, "sustained").path("accessCheck").isNull()).as("nothing to read").isTrue();
        assertThat(data.accessCheckRequest("parking-anna")).doesNotExist();
    }

    @Test
    @DisplayName("the readiness and the start refuse for the same reasons, with the same words")
    void readinessAgreesWithTheStart() throws IOException {
        String target = "https://new.example.org";
        assertThat(create(ANNA, "parking-anna", target).outcome()).isEqualTo("200");
        JsonNode open = readiness(ANNA, "trial");
        assertThat(conditions(open)).containsExactly("ROLE READY", "CONFIGURATION READY", "KEY MISSING",
                "TARGET WAITING", "KRONOS READY");
        assertThat(condition(open, "TARGET").path("who").asString()).isEqualTo("ADMINISTRATOR");
        Answer noKey = startRun(ANNA, "parking-anna");
        assertThat(noKey.outcome()).isEqualTo("422 NO_KEY");
        assertThat(condition(open, "KEY").at("/details/0").asString()).isEqualTo(noKey.json().path("message").asString());

        saveKey(ANNA, "parking-anna");
        Answer notApproved = startRun(ANNA, "parking-anna");
        assertThat(notApproved.outcome()).isEqualTo("409 TARGET_NOT_APPROVED");
        assertThat(condition(readiness(ANNA, "trial"), "TARGET").at("/details/0").asString())
                .isEqualTo(notApproved.json().path("message").asString());

        approve(ADMIN, "parking-anna", target);
        assertThat(readiness(ANNA, "trial").path("ready").asBoolean()).isTrue();
        String runId = queuedRun(ANNA, "parking-anna");
        assertThat(condition(readiness(ANNA, "trial"), "KRONOS").path("state").asString()).isEqualTo("WAITING");
        assertThat(startRun(ANNA, "parking-anna").outcome()).isEqualTo("409 BUSY");
        finish(runId);
        keepTestData(runId, "parking-anna", target);
        JsonNode kept = readiness(ANNA, "trial");
        assertThat(condition(kept, "TEST_DATA").path("state").asString()).as("asked before the start")
                .isEqualTo("WARNING");
        assertThat(kept.path("ready").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("the report shows the official record apart from the verdict; a run never started is never complete")
    void officialRecordInReport() throws IOException {
        readyForOfficialRuns();
        String gated = officialStart(ANNA, "parking-anna").json().at("/run/runId").asString();
        JsonFiles.write(data.status(gated), new RunStatus("1", gated, RunState.NOT_STARTED,
                RunStage.VALIDATE, null, 0, 1, Instant.now(), null,
                "MONITORING_NOT_READY: the monitor has not confirmed that it can read the application. Nothing was sent"));
        Files.delete(data.request(gated));
        JsonNode notExecuted = infrastructure(ANNA, gated).path("official");
        assertThat(notExecuted.path("record").asString()).isEqualTo("NOT_EXECUTED");
        assertThat(notExecuted.at("/reasons/0").asString()).contains("MONITORING_NOT_READY");

        String runId = officialStart(ANNA, "parking-anna").json().at("/run/runId").asString();
        assertThat(infrastructure(ANNA, runId).path("official").isNull()).isTrue();
        finishOfficial(runId, Verdict.FAIL, Duration.ofMinutes(20));
        monitoring.completeRequests();
        assertThat(infrastructure(ANNA, runId).at("/official/record").asString()).isEqualTo("EVIDENCE_PENDING");
        collectedOfficial(runId, false, Instant.now());
        JsonNode complete = infrastructure(ANNA, runId).path("official");
        assertThat(complete.path("record").asString()).isEqualTo("COMPLETE");
        assertThat(complete.path("evidence").asString()).isEqualTo("COMPLETE");
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/verdict").asString()).isEqualTo("FAIL");

        collectedOfficial(runId, true, Instant.now());
        JsonNode gap = infrastructure(ANNA, runId).path("official");
        assertThat(gap.path("record").asString()).isEqualTo("EVIDENCE_PENDING");
        assertThat(gap.at("/reasons/0").asString()).isEqualTo("Cloud Run service 1, sustained-1: CPU per instance, "
                + "mean has no value for a full minute of the measured load");
        assertThat(gap.path("nextAttemptAt").isNull()).isFalse();
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/verdict").asString())
                .as("missing evidence never changes a verdict").isEqualTo("FAIL");
    }

    @Test
    @DisplayName("people with a role see the official record of earlier and later official runs; it never changes a verdict")
    void officialRecordForSharedPeople() throws IOException {
        withCarl();
        readyForOfficialRuns();
        String earlier = officialStart(ANNA, "parking-anna").json().at("/run/runId").asString();
        finishOfficial(earlier, Verdict.PASS, Duration.ofMinutes(40));
        monitoring.completeRequests();
        collectedOfficial(earlier, false, Instant.now());
        grant(ANNA, "parking-anna", BEN, "RUNNER");
        grant(ANNA, "parking-anna", CARL, "VIEWER");

        assertThat(officialStart(CARL, "parking-anna").outcome()).isEqualTo("403 FORBIDDEN");
        Answer started = officialStart(BEN, "parking-anna");
        assertThat(started.outcome()).as(started.text()).isEqualTo("202");
        String later = started.json().at("/run/runId").asString();
        finishOfficial(later, Verdict.FAIL, Duration.ofMinutes(20));
        monitoring.completeRequests();
        for (String person : List.of(BEN, CARL)) {
            assertThat(infrastructure(person, earlier).at("/official/record").asString()).as(person)
                    .isEqualTo("COMPLETE");
            assertThat(infrastructure(person, later).at("/official/record").asString()).as(person)
                    .isEqualTo("EVIDENCE_PENDING");
            assertThat(get(person, "/api/runs/" + earlier).json().at("/run/verdict").asString()).isEqualTo("PASS");
            assertThat(get(person, "/api/runs/" + later).json().at("/run/verdict").asString()).isEqualTo("FAIL");
        }
    }

    @Test
    @DisplayName("missing evidence is asked for again after 6 hours, for 7 days; collecting again keeps the need")
    void retryMissingEvidence() throws IOException {
        readyForOfficialRuns();
        String runId = officialStart(ANNA, "parking-anna").json().at("/run/runId").asString();
        finishOfficial(runId, Verdict.PASS, Duration.ofHours(8));
        monitoring.completeRequests();
        collectedOfficial(runId, true, Instant.now().minus(Duration.ofHours(1)));
        String token = request(runId).token();
        monitoring.retryMissingEvidence();
        assertThat(request(runId).token()).as("the last attempt is too recent").isEqualTo(token);

        collectedOfficial(runId, true, Instant.now().minus(Duration.ofHours(7)));
        monitoring.retryMissingEvidence();
        assertThat(request(runId).token()).isNotEqualTo(token);
        assertThat(request(runId).evidenceRequired()).isTrue();
        assertThat(request(runId).executions()).as("the load times stay").hasSize(1);

        collectedOfficial(runId, true, Instant.now());
        assertThat(post(ANNA, "/api/runs/" + runId + "/infrastructure").outcome()).isEqualTo("202");
        assertThat(request(runId).evidenceRequired()).as("collecting again keeps the need").isTrue();

        String old = officialStart(ANNA, "parking-anna").json().at("/run/runId").asString();
        finishOfficial(old, Verdict.PASS, Duration.ofDays(8));
        monitoring.completeRequests();
        collectedOfficial(old, true, Instant.now().minus(Duration.ofDays(1)));
        String oldToken = request(old).token();
        monitoring.retryMissingEvidence();
        assertThat(request(old).token()).as("7 days after the load nobody asks").isEqualTo(oldToken);
        assertThat(infrastructure(ANNA, old).at("/official/record").asString()).isEqualTo("EVIDENCE_INCOMPLETE");
    }

    // Application roles, sharing with all participants and the authorization of every endpoint (decision 106).

    private static final String DAVE = "dave@example.com";
    private static final String EVE = "eve@example.com";
    private static final String FRANK = "frank@example.com";

    private void withEveryone() throws IOException {
        access("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + ANNA + "\", \"" + BEN + "\", \"" + CARL
                + "\", \"" + DAVE + "\", \"" + EVE + "\", \"" + FRANK + "\"]}");
    }

    private Answer shareWithAll(String person, String id, String role) {
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/access-all", Map.of("role", role));
    }

    private Answer grantSeveral(String person, String id, List<String> emails, String role) {
        return send(person, HttpMethod.POST, "/api/applications/" + id + "/access",
                Map.of("emails", emails, "role", role));
    }

    private String roleOf(String person, String id) {
        Answer answer = get(person, "/api/applications/" + id);
        return answer.status() == 200 ? answer.json().at("/summary/role").asString() : answer.outcome();
    }

    @Test
    @DisplayName("a viewer reads the application and every run with names, and cannot start, stop, clean up or change")
    void viewer() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        String before = finishedRun(ANNA, "parking-anna");
        assertThat(grant(ANNA, "parking-anna", CARL, "VIEWER").outcome()).isEqualTo("200");

        JsonNode opened = get(CARL, "/api/applications/parking-anna").json();
        assertThat(opened.at("/summary/role").asString()).isEqualTo("VIEWER");
        assertThat(opened.path("configuration").isNull()).isTrue();
        assertThat(get(CARL, "/api/runs/" + before + "/result").text()).contains("PRIVATE-batch");
        assertThat(get(CARL, "/api/runs/" + before).json().at("/run/baseUrl").asString()).isEqualTo(TARGET);
        assertThat(startRun(CARL, "parking-anna").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(post(CARL, "/api/runs/" + before + "/cancel").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(get(CARL, "/api/runs/" + before + "/evidence").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(share(CARL, before, "SHARED").outcome()).isEqualTo("403 FORBIDDEN");

        String after = finishedRun(ANNA, "parking-anna");
        keepTestData(after, "parking-anna", TARGET);
        assertThat(get(CARL, "/api/runs").json().toString()).as("past and future runs").contains(before).contains(after);
        assertThat(post(CARL, "/api/runs/" + after + "/cleanup").outcome()).isEqualTo("403 FORBIDDEN");
        JsonNode progress = get(CARL, "/api/runs/" + after).json();
        assertThat(progress.path("pendingCleanup").isNull()).as("no cleanup offered to who may not do it").isTrue();
        assertThat(progress.at("/run/cleanup").asString()).isEqualTo("KEPT");
        assertThat(get(ANNA, "/api/runs/" + after).json().at("/pendingCleanup/runId").asString()).isEqualTo(after);
        assertThat(grant(ANNA, "parking-anna", CARL, "RUNNER").json().at("/grants/0/role").asString())
                .as("changing the role replaces it").isEqualTo("RUNNER");
        assertThat(roleOf(CARL, "parking-anna")).isEqualTo("RUNNER");
    }

    @Test
    @DisplayName("shared with all, every participant has the role, also one registered later, unless excluded")
    void everyone() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        assertThat(shareWithAll(ANNA, "parking-anna", "OWNER").outcome()).isEqualTo("422 INVALID_ROLE");
        assertThat(shareWithAll(BEN, "parking-anna", "VIEWER").outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(shareWithAll(ANNA, "parking-anna", "VIEWER").json().at("/everyone/role").asString())
                .isEqualTo("VIEWER");
        assertThat(roleOf(BEN, "parking-anna")).isEqualTo("VIEWER");
        assertThat(get(CARL, "/api/runs/" + runId + "/result").outcome()).isEqualTo("200");

        withEveryone();
        assertThat(roleOf(DAVE, "parking-anna")).as("registered after the sharing").isEqualTo("VIEWER");
        assertThat(grant(ANNA, "parking-anna", BEN, "RUNNER").outcome()).isEqualTo("200");
        assertThat(roleOf(BEN, "parking-anna")).as("the higher of the two roles").isEqualTo("RUNNER");

        JsonNode revoked = revoke(ANNA, "parking-anna", CARL).json();
        assertThat(revoked.at("/excluded/0/email").asString()).isEqualTo(CARL);
        assertThat(revoked.at("/excluded/0/excludedBy").asString()).isEqualTo(ANNA);
        assertThat(roleOf(CARL, "parking-anna")).isEqualTo("404 NOT_FOUND");
        assertThat(get(CARL, "/api/runs/" + runId).outcome()).isEqualTo("404 NOT_FOUND");
        assertThat(get(CARL, "/api/runs").json().toString()).doesNotContain(runId);
        revoke(ANNA, "parking-anna", BEN);
        assertThat(roleOf(BEN, "parking-anna")).as("the direct grant and the sharing with all end together")
                .isEqualTo("404 NOT_FOUND");

        assertThat(send(ANNA, HttpMethod.DELETE, "/api/applications/parking-anna/access-all", null).json()
                .path("everyone").isNull()).isTrue();
        assertThat(roleOf(DAVE, "parking-anna")).isEqualTo("404 NOT_FOUND");
        shareWithAll(ANNA, "parking-anna", "RUNNER");
        assertThat(roleOf(DAVE, "parking-anna")).isEqualTo("RUNNER");
        assertThat(roleOf(CARL, "parking-anna")).as("exclusions survive turning the sharing off and on")
                .isEqualTo("404 NOT_FOUND");
        assertThat(grant(ANNA, "parking-anna", CARL, "VIEWER").json().path("excluded").toString())
                .as("a direct grant ends the exclusion").doesNotContain(CARL);
        assertThat(roleOf(CARL, "parking-anna")).as("and the sharing with all counts again").isEqualTo("RUNNER");
    }

    @Test
    @DisplayName("several participants get a role at once, and nobody does when one of them cannot")
    void several() throws IOException {
        withEveryone();
        ready(ANNA, "parking-anna", TARGET);
        assertThat(grantSeveral(ANNA, "parking-anna", List.of(BEN, "outsider@example.com", CARL), "VIEWER").outcome())
                .isEqualTo("422 NOT_A_PARTICIPANT");
        assertThat(get(ANNA, "/api/applications/parking-anna/access").json().path("grants")).isEmpty();
        assertThat(grantSeveral(ANNA, "parking-anna", List.of(ANNA, BEN), "VIEWER").outcome())
                .isEqualTo("422 NOT_A_PARTICIPANT");

        JsonNode access = grantSeveral(ANNA, "parking-anna", List.of("Ben@Example.com", CARL, DAVE), "VIEWER").json();
        assertThat(access.path("grants")).hasSize(3);
        assertThat(access.path("candidates").toString()).contains(EVE).contains(FRANK).doesNotContain(BEN);
        assertThat(send(ANNA, HttpMethod.POST, "/api/applications/parking-anna/access",
                Map.of("emails", List.of(), "role", "VIEWER")).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("every change of sharing, approval and visibility is audited with the verified actor")
    void audited() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        String runId = finishedRun(ANNA, "parking-anna");
        grant(ANNA, "parking-anna", BEN, "VIEWER");
        shareWithAll(ANNA, "parking-anna", "VIEWER");
        revoke(ANNA, "parking-anna", CARL);
        share(ANNA, runId, "SHARED");

        String audit;
        try (Stream<Path> files = Files.list(directory.resolve("data/audit"))) {
            audit = Files.readString(files.findFirst().orElseThrow());
        }
        assertThat(audit.lines()).anySatisfy(line -> assertThat(line).contains("\"actor\":\"" + ADMIN + "\"")
                .contains("TARGET_APPROVED"));
        assertThat(audit).contains("\"action\":\"ACCESS_GRANTED\"", "\"subject\":\"" + BEN + "\"",
                "\"detail\":\"VIEWER\"", "SHARED_WITH_ALL", "ACCESS_REVOKED", "REPORT_SHARED")
                .doesNotContain("key-of-");
    }

    @Test
    @DisplayName("a sharing file of the older format counts each person as a runner, and is never written back")
    void olderSharingFile() throws IOException {
        withCarl();
        ready(ANNA, "parking-anna", TARGET);
        Files.writeString(data.applicationOwner("parking-anna"), "{\"owner\":\"" + ANNA
                + "\",\"createdAt\":\"2026-12-20T10:00:00Z\",\"sharedWith\":[{\"email\":\"" + BEN
                + "\",\"grantedAt\":\"2026-12-20T11:00:00Z\"}]}");

        assertThat(roleOf(BEN, "parking-anna")).isEqualTo("RUNNER");
        assertThat(roleOf(CARL, "parking-anna")).isEqualTo("404 NOT_FOUND");
        grant(ANNA, "parking-anna", CARL, "VIEWER");
        String written = Files.readString(data.applicationOwner("parking-anna"));
        assertThat(written).doesNotContain("sharedWith").contains("\"grants\"").contains(BEN).contains(CARL);
    }

    // Participant access through the monitor (decision 107).

    @Test
    @DisplayName("participants come from the monitor's snapshot; when it is old or missing only administrators enter")
    void participantsFromTheSnapshot() throws IOException {
        snapshot(List.of(ANNA), Instant.now().minus(Duration.ofMinutes(10)), true);
        assertThat(get(ANNA, "/api/me").outcome()).as("5 to 15 minutes: participants still enter").isEqualTo("200");
        assertThat(get(BEN, "/api/me").outcome()).isEqualTo("403 NOT_REGISTERED");

        snapshot(List.of(ANNA), Instant.now().minus(Duration.ofMinutes(16)), true);
        assertThat(get(ANNA, "/api/me").outcome()).isEqualTo("503 ACCESS_STATE_STALE");
        assertThat(get(ADMIN, "/api/me").outcome()).isEqualTo("200");

        Files.delete(data.participants());
        assertThat(get(ANNA, "/api/me").outcome()).isEqualTo("503 ACCESS_STATE_STALE");
        assertThat(get(ADMIN, "/api/admin/access").json().path("mayChange").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("an administrator asks the monitor for a change; a removal refuses the person at once")
    void participantChange() {
        Answer asked = send(ADMIN, HttpMethod.POST, "/api/admin/access/changes",
                Map.of("add", List.of(" Carl@Example.com "), "remove", List.of(BEN)));
        assertThat(asked.outcome()).isEqualTo("202");
        String id = asked.json().path("id").asString();
        AccessChangeRequest written = JsonFiles.read(data.accessRequest(id), AccessChangeRequest.class);
        assertThat(written.actor()).isEqualTo(ADMIN);
        assertThat(written.add()).containsExactly(CARL);
        assertThat(written.remove()).containsExactly(BEN);
        assertThat(get(ADMIN, "/api/admin/audit?action=PARTICIPANT_CHANGE").json().get(0).path("detail").asString())
                .isEqualTo("add: " + CARL + "; remove: " + BEN);

        assertThat(get(BEN, "/api/applications").outcome()).as("removal pending").isEqualTo("403 NOT_REGISTERED");
        assertThat(get(ANNA, "/api/applications").outcome()).isEqualTo("200");
        JsonNode page = get(ADMIN, "/api/admin/access").json();
        assertThat(page.path("participants").toString()).contains("{\"email\":\"" + BEN + "\",\"status\":\"REMOVING\"}",
                "{\"email\":\"" + CARL + "\",\"status\":\"ADDING\"}");
        assertThat(page.at("/policy/freshness").asString()).isEqualTo("FRESH");
        assertThat(page.path("pending")).hasSize(1);

        JsonFiles.write(data.accessChange(id), new AccessChangeResult(id, Instant.now(), null, List.of(
                new AccessChangeResult.Outcome(CARL, AccessChangeKind.ADDED, null),
                new AccessChangeResult.Outcome(BEN, AccessChangeKind.REMOVED, null))));
        assertThat(get(ADMIN, "/api/admin/access/changes/" + id).json().at("/result/outcomes/0/kind").asString())
                .isEqualTo("ADDED");
        assertThat(get(ADMIN, "/api/admin/access").json().path("pending")).isEmpty();
        assertThat(Files.exists(data.accessRequest(id))).as("answered requests are removed").isFalse();
        assertThat(get(ADMIN, "/api/admin/access/changes/..%2Fparticipants").outcome()).startsWith("404");
        assertThat(send(ADMIN, HttpMethod.POST, "/api/admin/access/changes", Map.of("remove", List.of(ANNA))).outcome())
                .isEqualTo("202");
        assertThat(get(ADMIN, "/api/admin/audit?action=PARTICIPANT_CHANGE").json().get(0).path("detail").asString())
                .isEqualTo("remove: " + ANNA);
    }

    @Test
    @DisplayName("changes and approvals wait for a fresh list, and a deployment that only lists refuses changes")
    void staleOrReadOnly() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        snapshot(List.of(ANNA, BEN), Instant.now().minus(Duration.ofMinutes(6)), true);
        assertThat(send(ADMIN, HttpMethod.POST, "/api/admin/access/changes", Map.of("add", List.of(CARL))).outcome())
                .isEqualTo("503 ACCESS_STATE_STALE");
        assertThat(send(ADMIN, HttpMethod.PUT, "/api/applications/parking-anna/target-approval",
                Map.of("origin", TARGET)).outcome()).isEqualTo("503 ACCESS_STATE_STALE");

        snapshot(List.of(ANNA, BEN), Instant.now(), false);
        assertThat(send(ADMIN, HttpMethod.POST, "/api/admin/access/changes", Map.of("add", List.of(CARL))).outcome())
                .isEqualTo("409 ACCESS_CHANGES_DISABLED");
        assertThat(send(ADMIN, HttpMethod.POST, "/api/admin/access/changes", Map.of("add", List.of())).outcome())
                .isEqualTo("422 INVALID_CHANGE");
        assertThat(send(ADMIN, HttpMethod.POST, "/api/admin/access/changes", Map.of("add", List.of("no address")))
                .outcome()).isEqualTo("422 INVALID_ADDRESS");
    }

    @Test
    @DisplayName("until the switch, the participants of access.json enter, nothing is changed, and the page compares")
    void beforeTheSwitch() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        Files.delete(data.participants());
        accessFile("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + ANNA + "\", \"" + BEN + "\"]}");

        assertThat(get(ANNA, "/api/me").outcome()).as("no reading of the policy needed").isEqualTo("200");
        assertThat(get(CARL, "/api/me").outcome()).isEqualTo("403 NOT_REGISTERED");
        JsonNode page = get(ADMIN, "/api/admin/access").json();
        assertThat(page.path("source").asString()).isEqualTo("ACCESS_FILE");
        assertThat(page.path("mayChange").asBoolean()).isFalse();
        assertThat(page.path("participants").toString()).contains(ANNA, BEN);
        assertThat(page.path("whyNot").asString()).contains("kronosctl participants-from-iam", "not read the IAP policy");
        assertThat(send(ADMIN, HttpMethod.POST, "/api/admin/access/changes", Map.of("add", List.of(CARL))).outcome())
                .isEqualTo("409 PARTICIPANTS_IN_ACCESS_FILE");
        assertThat(Files.exists(data.accessRequests()) ? Files.list(data.accessRequests()).count() : 0).isZero();
        assertThat(send(ADMIN, HttpMethod.PUT, "/api/applications/parking-anna/target-approval",
                Map.of("origin", TARGET)).outcome()).as("approvals need no reading either").isEqualTo("200");

        snapshot(List.of(ANNA), Instant.now(), true);
        assertThat(get(ADMIN, "/api/admin/access").json().path("whyNot").asString())
                .contains("switch is not possible", "not in the IAP policy: " + BEN);
        snapshot(List.of(ANNA, BEN), Instant.now(), true);
        assertThat(get(ADMIN, "/api/admin/access").json().path("whyNot").asString())
                .contains("read the same participants");
    }

    @Test
    @DisplayName("the audit shows the portal's and the monitor's lines together, newest first, and filters")
    void auditPage() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        Path monitorAudit = data.accessAudit(YearMonth.now(ZoneOffset.UTC));
        Files.createDirectories(monitorAudit.getParent());
        Files.writeString(monitorAudit, "{\"at\":\"" + Instant.now().plusSeconds(5) + "\",\"action\":"
                + "\"CHANGED_OUTSIDE_KRONOS\",\"detail\":\"added: user:x@example.com\"}\nnot json\n");

        JsonNode all = get(ADMIN, "/api/admin/audit").json();
        assertThat(all.get(0).path("source").asString()).isEqualTo("MONITOR");
        assertThat(all.toString()).contains("ACCESS_GRANTED", "TARGET_APPROVED");
        assertThat(get(ADMIN, "/api/admin/audit?actor=" + ANNA + "&action=granted").json())
                .allSatisfy(line -> assertThat(line.path("action").asString()).isEqualTo("ACCESS_GRANTED"));
    }

    /** Plays the VM: takes the request to stop Kronos as soon as it is there, and answers. */
    private CompletableFuture<Void> vm(String answer) {
        return CompletableFuture.runAsync(() -> {
            await().pollInterval(Duration.ofMillis(10)).until(() -> Files.deleteIfExists(data.stopRequest()));
            JsonFiles.writeText(data.stopAnswer(), answer);
        });
    }

    @Test
    @DisplayName("an administrator stops Kronos, or learns why the VM refuses; both are audited, and the last answer stays")
    void stopKronos() {
        assertThat(get(ADMIN, "/api/admin/stop").text()).isEqualTo("{\"stopping\":false,\"reasons\":[]}");

        vm("{\"stopping\": false, \"reasons\": [\"A benchmark is running.\", \"A cleanup is waiting.\"]}");
        JsonNode refused = post(ADMIN, "/api/admin/stop").json();
        assertThat(refused.path("stopping").asBoolean()).isFalse();
        assertThat(refused.path("reasons").valueStream().map(JsonNode::asString))
                .containsExactly("A benchmark is running.", "A cleanup is waiting.");

        vm("{\"stopping\": true, \"reasons\": []}");
        assertThat(post(ADMIN, "/api/admin/stop").json().path("stopping").asBoolean()).isTrue();
        assertThat(get(ADMIN, "/api/admin/stop").json().path("stopping").asBoolean()).isTrue();

        assertThat(get(ADMIN, "/api/admin/audit?action=stop").json().valueStream()
                .map(line -> line.path("actor").asString() + " " + line.path("action").asString() + " "
                        + line.path("detail").asString("")))
                .containsExactly(ADMIN + " STOP_REQUESTED ",
                        ADMIN + " STOP_REFUSED A benchmark is running. A cleanup is waiting.",
                        ADMIN + " STOP_REQUESTED ");
    }

    @Test
    @DisplayName("a participant who asks to stop Kronos is refused before anything reaches the VM")
    void onlyAdministratorsStop() {
        assertThat(post(ANNA, "/api/admin/stop").outcome()).isEqualTo("403 FORBIDDEN");
        assertThat(data.stopRequest()).doesNotExist();
        assertThat(get(ADMIN, "/api/admin/audit?action=stop").json()).isEmpty();
    }

    // The authorization matrix. "ok" passes the check of rights: any answer below 500 but 401, 403 and 404.

    private static final List<String> PERSONS = List.of(ADMIN, ANNA, BEN, CARL, DAVE, EVE, FRANK);

    /**
     * What each person gets, in the order of {@link #PERSONS}: an administrator, the owner, a runner, a direct viewer, a
     * viewer through the sharing with all, an excluded participant, and the runner who started the run and was revoked.
     * The run belongs to Anna's application, was started by Frank, is finished and keeps test data.
     */
    private static final Map<String, List<String>> MATRIX = Map.ofEntries(
            Map.entry("GET /api/applications", all("ok")),
            Map.entry("GET /api/applications/{id}", row("ok ok ok ok ok 404 404")),
            Map.entry("PUT /api/applications/{id}", row("ok ok 403 403 403 409 409")),
            Map.entry("DELETE /api/applications/{id}", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/management-key", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/target-approval", row("ok 403 403 403 403 404 404")),
            Map.entry("DELETE /api/applications/{id}/target-approval", row("ok 403 403 403 403 404 404")),
            Map.entry("GET /api/applications/{id}/access", row("ok ok 403 403 403 404 404")),
            Map.entry("POST /api/applications/{id}/access", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/access/{email}", row("ok ok 403 403 403 404 404")),
            Map.entry("DELETE /api/applications/{id}/access/{email}", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/access-all", row("ok ok 403 403 403 404 404")),
            Map.entry("DELETE /api/applications/{id}/access-all", row("ok ok 403 403 403 404 404")),
            Map.entry("GET /api/applications/{id}/monitoring", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/monitoring", row("ok ok 403 403 403 404 404")),
            Map.entry("DELETE /api/applications/{id}/monitoring", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/monitoring/approval", row("ok 403 403 403 403 404 404")),
            Map.entry("DELETE /api/applications/{id}/monitoring/approval", row("ok 403 403 403 403 404 404")),
            Map.entry("POST /api/applications/{id}/monitoring/check", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/monitoring/hosting", row("ok ok 403 403 403 404 404")),
            Map.entry("POST /api/applications/{id}/monitoring/confirmation", row("ok ok 403 403 403 404 404")),
            Map.entry("PUT /api/applications/{id}/monitoring/outside-approval", row("ok 403 403 403 403 404 404")),
            Map.entry("DELETE /api/applications/{id}/monitoring/outside-approval", row("ok 403 403 403 403 404 404")),
            Map.entry("GET /api/worker", all("ok")),
            Map.entry("GET /api/runs", all("ok")),
            Map.entry("POST /api/runs", row("ok ok ok 403 403 404 404")),
            Map.entry("GET /api/runs/in-the-way", row("ok ok ok ok ok 404 404")),
            Map.entry("GET /api/runs/readiness", row("ok ok ok ok ok 404 404")),
            Map.entry("POST /api/runs/readiness", row("ok ok ok 403 403 404 404")),
            Map.entry("GET /api/runs/{runId}", row("ok ok ok ok ok 404 ok")),
            Map.entry("GET /api/runs/{runId}/cases", row("ok ok ok ok ok 404 403")),
            Map.entry("GET /api/runs/{runId}/result", row("ok ok ok ok ok 404 403")),
            Map.entry("GET /api/runs/{runId}/infrastructure", row("ok ok ok ok ok 404 403")),
            Map.entry("POST /api/runs/{runId}/infrastructure", row("ok ok 403 403 403 404 403")),
            Map.entry("GET /api/runs/{runId}/evidence", row("ok ok 403 403 403 404 403")),
            Map.entry("POST /api/runs/{runId}/cleanup", row("ok ok 403 403 403 404 ok")),
            Map.entry("POST /api/runs/{runId}/cancel", row("ok ok 403 403 403 404 ok")),
            Map.entry("PUT /api/runs/{runId}/visibility", row("ok ok 403 403 403 404 403")),
            Map.entry("DELETE /api/runs/{runId}", row("ok 403 403 403 403 404 403")),
            Map.entry("GET /api/admin/access", row("ok 403 403 403 403 403 403")),
            Map.entry("POST /api/admin/access/changes", row("ok 403 403 403 403 403 403")),
            Map.entry("GET /api/admin/access/changes/{changeId}", row("ok 403 403 403 403 403 403")),
            Map.entry("GET /api/admin/audit", row("ok 403 403 403 403 403 403")),
            Map.entry("GET /api/admin/stop", row("ok 403 403 403 403 403 403")),
            Map.entry("POST /api/admin/stop", row("ok 403 403 403 403 403 403")));

    /** Endpoints that concern no application and no run, so the same for everybody who is signed in. */
    private static final List<String> NOT_SCOPED = List.of("GET /api/me", "GET /api/examples",
            "GET /api/integration-examples", "GET /api/contract", "GET /api/documentation", "POST /api/previews",
            "GET /api/workloads", "POST /api/workloads/preview", "GET /api/demo", "POST /api/demo");

    private static List<String> row(String outcomes) {
        return List.of(outcomes.split(" "));
    }

    private static List<String> all(String outcome) {
        return Collections.nCopies(PERSONS.size(), outcome);
    }

    @Test
    @DisplayName("every endpoint of the portal is in the authorization matrix or named as concerning no application")
    void matrixCoversEveryEndpoint(
            @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings) {
        Set<String> endpoints = new TreeSet<>();
        mappings.getHandlerMethods().keySet().forEach(info -> info.getMethodsCondition().getMethods()
                .forEach(method -> info.getPatternValues().forEach(pattern -> endpoints.add(method + " " + pattern))));
        Set<String> known = new TreeSet<>(MATRIX.keySet());
        known.addAll(NOT_SCOPED);

        assertThat(endpoints).as("a new endpoint needs a row in the matrix").isSubsetOf(known);
        assertThat(MATRIX.keySet()).as("every row names an endpoint").isSubsetOf(endpoints);
        assertThat(MATRIX.values()).allSatisfy(outcomes -> assertThat(outcomes).hasSameSizeAs(PERSONS));
    }

    static Stream<Arguments> matrix() {
        return MATRIX.entrySet().stream().sorted(Map.Entry.comparingByKey()).flatMap(entry ->
                IntStream.range(0, PERSONS.size()).mapToObj(index ->
                        Arguments.of(entry.getKey(), PERSONS.get(index),
                                entry.getValue().get(index))));
    }

    @ParameterizedTest(name = "{0} as {1}: {2}")
    @MethodSource("matrix")
    @DisplayName("the authorization matrix")
    void authorization(String endpoint, String person, String expected) throws IOException {
        withEveryone();
        monitored();
        grant(ANNA, "parking-anna", BEN, "RUNNER");
        grant(ANNA, "parking-anna", CARL, "VIEWER");
        grant(ANNA, "parking-anna", FRANK, "RUNNER");
        shareWithAll(ANNA, "parking-anna", "VIEWER");
        revoke(ANNA, "parking-anna", EVE);
        String runId = queuedRun(FRANK, "parking-anna");
        finish(runId);
        keepTestData(runId, "parking-anna", TARGET);
        revoke(ANNA, "parking-anna", FRANK);

        // So that "ok" is a success, not a refusal for a missing precondition.
        if (endpoint.endsWith("/confirmation")) {
            assertThat(hosting(ADMIN, "parking-anna", "GOOGLE_CLOUD").outcome()).isEqualTo("200");
        } else if (endpoint.endsWith("/outside-approval")) {
            assertThat(hosting(ADMIN, "parking-anna", "OUTSIDE_GOOGLE_CLOUD").outcome()).isEqualTo("200");
        }
        if (endpoint.equals("POST /api/admin/stop") && person.equals(ADMIN)) {
            vm("{\"stopping\": true, \"reasons\": []}");
        }
        String changeId = endpoint.contains("{changeId}") ? send(ADMIN, HttpMethod.POST, "/api/admin/access/changes",
                Map.of("add", List.of("new@example.com"))).json().path("id").asString() : "";
        String[] parts = endpoint.split(" ", 2);
        String path = parts[1].replace("{id}", "parking-anna").replace("{runId}", runId).replace("{changeId}", changeId)
                .replace("{email}", DAVE).replace("in-the-way", "in-the-way?applicationId=parking-anna")
                .replace("readiness", "readiness?applicationId=parking-anna&preset=trial");
        Object body = switch (endpoint) {
            case "PUT /api/applications/{id}" -> Map.of("configuration", configuration("parking-anna", TARGET));
            case "PUT /api/applications/{id}/management-key" -> Map.of("key", "another-key");
            case "PUT /api/applications/{id}/target-approval" -> Map.of("origin", TARGET);
            case "POST /api/applications/{id}/access" -> Map.of("emails", List.of(DAVE), "role", "RUNNER");
            case "PUT /api/applications/{id}/access/{email}", "PUT /api/applications/{id}/access-all" ->
                    Map.of("role", "RUNNER");
            case "PUT /api/applications/{id}/monitoring" -> settings(PROJECT, "private-service");
            case "PUT /api/applications/{id}/monitoring/approval" -> Map.of("projectId", PROJECT);
            case "PUT /api/applications/{id}/monitoring/hosting" -> Map.of("where", "GOOGLE_CLOUD");
            case "POST /api/runs" -> Map.of("applicationId", "parking-anna", "preset", "trial");
            case "PUT /api/runs/{runId}/visibility" -> Map.of("visibility", "SHARED");
            case "POST /api/admin/access/changes" -> Map.of("add", List.of("new@example.com"));
            default -> null;
        };
        Answer answer = send(person, HttpMethod.valueOf(parts[0]), path, body,
                endpoint.equals("PUT /api/applications/{id}") ? new String[] {"If-None-Match", "*"} : new String[0]);

        int status = answer.status();
        String actual = status == 401 || status == 403 || status == 404 || status >= 500 ? String.valueOf(status)
                : status == 409 && (expected.equals("409") || endpoint.matches(".*/(hosting|confirmation|outside-approval)")) ? "409"
                : "ok";
        assertThat(actual).as(answer.text()).isEqualTo(expected);
    }
}

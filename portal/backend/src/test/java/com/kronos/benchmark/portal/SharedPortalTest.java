package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.repository.RunRepository;
import com.kronos.benchmark.portal.security.IapTokenVerifier;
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
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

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
        registry.add("portal.auth.iap-keys", () -> "http://127.0.0.1:" + keys.getAddress().getPort() + "/keys");
    }

    @AfterAll
    static void stopKeys() {
        keys.stop(0);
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
        access("{\"admins\": [\"" + ADMIN + "\"], \"participants\": [\"" + ANNA + "\", \"" + BEN + "\"]}");
        JsonFiles.write(data.heartbeat(), new Heartbeat(Instant.now(), null));
        portal = MockMvcTester.from(context, builder -> builder.addFilters(
                context.getBean("localRequestFilter", Filter.class),
                context.getBean("identityFilter", Filter.class)).build());
    }

    private static void access(String text) throws IOException {
        Path file = directory.resolve("access.json");
        FileTime before = Files.exists(file) ? Files.getLastModifiedTime(file) : FileTime.from(Instant.now());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(before.toInstant().plusSeconds(1)));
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
        status(runId, RunStatus.State.FINISHED);
        Files.delete(data.request(runId));
    }

    private void status(String runId, RunStatus.State state) {
        boolean finished = state == RunStatus.State.FINISHED;
        JsonFiles.write(data.status(runId), new RunStatus("1", runId, state,
                finished ? RunStatus.Stage.PUBLISH : RunStatus.Stage.EXECUTE, null, 1, 1, Instant.now(),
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
                    "metrics": { "submitted": 300, "answer": "PRIVATE-text", "latency": { "p95": 12.5, "mean": 9.5 } },
                    "cleanup": { "detail": "PRIVATE-cleanup" },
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

        status(runId, RunStatus.State.RUNNING);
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
        return send(person, HttpMethod.PUT, "/api/applications/" + id + "/access/" + email, null);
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
        assertThat(access.path("sharedWith")).isEmpty();
        assertThat(access.path("candidates").toString()).contains(BEN).contains(CARL).doesNotContain(ANNA);
        assertThat(grant(ANNA, "parking-anna", "outsider@example.com").outcome()).isEqualTo("422 NOT_A_PARTICIPANT");
        assertThat(grant(ANNA, "parking-anna", ANNA).outcome()).isEqualTo("422 NOT_A_PARTICIPANT");
        assertThat(grant(ANNA, "parking-anna", "Ben@Example.com").outcome()).isEqualTo("200");
        assertThat(grant(ANNA, "parking-anna", BEN).json().path("sharedWith")).hasSize(1);

        JsonNode summary = get(BEN, "/api/applications").json().get(0);
        assertThat(summary.path("id").asString()).isEqualTo("parking-anna");
        assertThat(summary.path("owner").asString()).isEqualTo(ANNA);
        assertThat(summary.path("managed").asBoolean()).isFalse();
        assertThat(summary.path("sharedWith").isNull()).as("who else has access is for the owner").isTrue();
        assertThat(summary.at("/target/status").asString()).isEqualTo("APPROVED");
        JsonNode owners = get(ANNA, "/api/applications").json().get(0);
        assertThat(owners.path("managed").asBoolean()).isTrue();
        assertThat(owners.at("/sharedWith/0/email").asString()).isEqualTo(BEN);
        assertThat(get(CARL, "/api/applications").json()).isEmpty();
        assertThat(get(CARL, "/api/applications/parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
    }

    @Test
    @DisplayName("who may run a shared application runs it, and cannot change it, its key, its access or its reports")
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

        assertThat(get(BEN, "/api/runs/" + private0).outcome()).as("the owner's own runs stay private")
                .isEqualTo("404 NOT_FOUND");
        assertThat(get(BEN, "/api/runs").json().toString()).contains(runId).doesNotContain(private0);
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/startedBy").asString()).isEqualTo(BEN);
        assertThat(get(ANNA, "/api/runs/" + runId).json().at("/run/mayShare").asBoolean()).isTrue();
        assertThat(share(ANNA, runId, "SHARED").outcome()).isEqualTo("200");
        JsonNode shared = get(CARL, "/api/runs/" + runId).json().path("run");
        assertThat(shared.path("startedBy").isNull()).as("readers of a shared report do not learn who started it")
                .isTrue();
        assertThat(shared.path("managed").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("revoking stops new runs, and the person keeps following, cleaning up and reading the runs started before")
    void revokeAccess() throws IOException {
        ready(ANNA, "parking-anna", TARGET);
        grant(ANNA, "parking-anna", BEN);
        String runId = queuedRun(BEN, "parking-anna");

        assertThat(revoke(ANNA, "parking-anna", BEN).json().path("sharedWith")).isEmpty();
        assertThat(get(BEN, "/api/applications/parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
        status(runId, RunStatus.State.RUNNING);
        assertThat(startRun(BEN, "parking-anna").outcome()).isEqualTo("404 NOT_FOUND");
        Answer active = get(BEN, "/api/runs/" + runId);
        assertThat(active.outcome()).as("the active run goes on, and stays readable").isEqualTo("200");
        assertThat(active.json().at("/run/state").asString()).isEqualTo("RUNNING");

        finish(runId);
        keepTestData(runId, "parking-anna", TARGET);
        assertThat(get(BEN, "/api/runs/" + runId + "/result").outcome()).isEqualTo("200");
        assertThat(get(BEN, "/api/worker").json().path("pendingCleanups").toString()).contains(runId);
        assertThat(get(ANNA, "/api/runs/in-the-way?applicationId=parking-anna").json().toString()).contains(runId);
        assertThat(post(BEN, "/api/runs/" + runId + "/cleanup").outcome()).isEqualTo("202");
        assertThat(revoke(ANNA, "parking-anna", BEN).outcome()).as("revoking twice changes nothing").isEqualTo("200");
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

        status(runId, RunStatus.State.RUNNING);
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
        assertThat(refused.text()).contains("owner of the application").doesNotContain(ownersRun);
        assertThat(post(BEN, "/api/runs/" + ownersRun + "/cleanup").outcome()).isEqualTo("404 NOT_FOUND");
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
}

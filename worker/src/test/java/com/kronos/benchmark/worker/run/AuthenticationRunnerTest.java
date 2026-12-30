package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.FakeParticipant.Received;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.lock.WorkerLock;
import com.kronos.benchmark.worker.model.Cancellation;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.Conformance;
import com.kronos.benchmark.worker.state.ActiveRun;
import com.kronos.benchmark.worker.state.StateStore;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The requests without a valid login, against an application with prepared answers. */
class AuthenticationRunnerTest {

    private static final String RUN = "20261217-100000-abcdef";
    private static final String BATCH = RUN + "-authentication";

    @TempDir
    private Path directory;

    private final FakeParticipant application = new FakeParticipant();
    private final Cancellation cancellation = new Cancellation();
    private WorkerLock lock;
    private StateStore state;

    @BeforeEach
    void start() {
        Path states = new DataLayout(directory).state();
        lock = WorkerLock.acquire(states);
        state = new StateStore(states, lock, "me");
        state.begin(new ActiveRun(RUN, "me", "reference-mock", Instant.EPOCH, Instant.EPOCH));
    }

    @AfterEach
    void stop() {
        lock.close();
        application.close();
    }

    private ParticipantConfiguration configuration(String example, String openOperation) {
        String text = TestData.text(example).replaceFirst("http://mock[a-z-]*:8080", application.baseUrl());
        if (openOperation != null) {
            text = text.replaceFirst("\"" + openOperation + "\": \\{", "\"" + openOperation + "\": {\"publicAccess\": true,");
        }
        return new ConfigurationReader().read(text).configuration();
    }

    private Conformance run(ParticipantConfiguration configuration) {
        RunSpec spec = new RunSpec("1", ParkingBenchmark.DEFINITION, RUN, Instant.EPOCH, Preset.TRIAL, 1, 10_000,
                Limits.PROPOSED, List.of(Workload.trial(50, 20, 15, 10, 50)), JsonMappers.standard().valueToTree(configuration));
        return new AuthenticationRunner(spec, Participant.connect(configuration, TestData.key(), TestData.LOCAL_TARGETS), state, cancellation)
                .run();
    }

    private void seeds(int users) {
        String all = IntStream.rangeClosed(1, users).mapToObj(i -> "{\"userId\":\"u" + i
                + "\",\"headers\":{\"Authorization\":\"Bearer token" + i + "\"},\"data\":{\"vehicleId\":" + i
                + ",\"initialBalance\":100}}").collect(Collectors.joining(","));
        String spaces = IntStream.rangeClosed(1, 80).mapToObj(i -> "{\"spaceId\":" + i + ",\"number\":" + i + "}")
                .collect(Collectors.joining(","));
        application.answer(200, "{\"batchId\":\"" + BATCH + "\",\"credentialsExpireAt\":\"2099-01-01T00:00:00Z\","
                + "\"booking\":{\"open\":true,\"date\":\"2026-12-17\",\"price\":10},\"spaces\":[" + spaces
                + "],\"users\":[" + all + "]}");
    }

    private void refusesWithoutLogin(String success) {
        application.answer(401, "").answer(401, "").answer(200, success);
    }

    private void status(int accounts) {
        application.answer(() -> """
                {"batchId":"%s","section":"status","settled":true,"outstanding":0,
                 "snapshotAt":"2026-12-16T10:00:00Z","serverTime":"2026-12-16T10:00:00Z","targetDate":null,
                 "priceMinor":null,"currency":null,
                 "totals":{"reservations":0,"charges":0,"accounts":%d,"operations":0},
                 "otherReservationsOnTargetDate":0,"evidence":{"charges":"TRANSACTIONS","balances":"AVAILABLE"}}"""
                .formatted(BATCH, accounts));
    }

    private void emptyAudit() {
        status(0);
        for (String section : List.of("reservations", "charges", "accounts", "operations")) {
            application.answer(200, "{\"batchId\":\"" + BATCH + "\",\"section\":\"" + section
                    + "\",\"items\":[],\"nextCursor\":null}");
        }
    }

    private void cleansUp() {
        application.answer(200, "{\"batchId\":\"" + BATCH + "\",\"status\":\"CLEAN\",\"remaining\":"
                + "{\"users\":0,\"reservations\":0,\"pendingOperations\":0}}");
        status(0);
    }

    private static List<CheckStatus> statuses(Conformance conformance) {
        return conformance.checks().stream().map(Check::status).toList();
    }

    private List<Received> business() {
        return application.received().stream()
                .filter(request -> !List.of("/api/seed", "/api/audit", "/api/cleanup").contains(request.path())).toList();
    }

    @Test
    @DisplayName("each API gets one request without, one with a changed and one with a valid login, each from another user")
    void requests() {
        seeds(9);
        application.answer(401, "").answer(401, "").answer(201, "{\"reservationId\":\"r\"}");
        refusesWithoutLogin("{\"spaces\":[]}");
        refusesWithoutLogin("{}");
        emptyAudit();
        cleansUp();

        Conformance conformance = run(configuration("standard-seed", null));

        List<String> logins = business().stream().map(Received::authorization).toList();
        assertThat(logins).containsExactly(null, "Bearer uplfo3", "Bearer token3", null, "Bearer uplfo6", "Bearer token6",
                null, "Bearer uplfo9", "Bearer token9");
        assertThat(business().stream().map(Received::body).filter(body -> body.contains("vehicleId")))
                .doesNotHaveDuplicates().hasSize(3);
        assertThat(statuses(conformance)).containsOnly(CheckStatus.PASS).hasSize(4);
        assertThat(conformance.cleanup().confirmed()).isTrue();
        assertThat(state.openBatches()).isEmpty();
        assertThat(conformance.toString()).doesNotContain("token", "uplfo", TestData.KEY);
    }

    @Test
    @DisplayName("an API that is open on purpose gets no such request")
    void openApi() {
        seeds(6);
        application.answer(401, "").answer(401, "").answer(201, "{\"reservationId\":\"r\"}");
        refusesWithoutLogin("{}");
        emptyAudit();
        cleansUp();

        Conformance conformance = run(configuration("standard-seed", "spaces"));

        assertThat(statuses(conformance)).containsExactlyInAnyOrder(
                CheckStatus.NOT_APPLICABLE, CheckStatus.PASS, CheckStatus.PASS, CheckStatus.PASS);
        assertThat(conformance.status()).isEqualTo(CheckStatus.PASS);
        assertThat(business()).hasSize(6).noneMatch(request -> request.path().contains("spaces"));
    }

    @Test
    @DisplayName("without any login in the configuration, nothing is sent at all")
    void noLogin() {
        Conformance conformance = run(configuration("no-login", null));

        assertThat(statuses(conformance)).containsOnly(CheckStatus.NOT_APPLICABLE).hasSize(3);
        assertThat(conformance.status()).isEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(conformance.cleanup()).isNull();
        assertThat(application.received()).isEmpty();
    }

    @Test
    @DisplayName("a failed seed leaves every check open, and the batch is cleaned up")
    void seedFails() {
        application.answer(400, "{\"code\":\"X\",\"message\":\"no\"}");
        cleansUp();

        Conformance conformance = run(configuration("standard-seed", null));

        assertThat(statuses(conformance)).containsOnly(CheckStatus.INCOMPLETE).hasSize(4);
        assertThat(conformance.cleanup().confirmed()).isTrue();
        assertThat(state.openBatches()).isEmpty();
    }

    @Test
    @DisplayName("test data that is left over keeps the application blocked")
    void cleanupFails() {
        seeds(9);
        application.answer(400, "{}");

        Conformance conformance = run(configuration("standard-seed", null));

        assertThat(conformance.status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(conformance.cleanup().confirmed()).isFalse();
        assertThat(state.openBatches()).singleElement().satisfies(batch -> assertThat(batch.batchId()).isEqualTo(BATCH));
    }

    @Test
    @DisplayName("a cancellation ends the requests, but not the cleanup")
    void cancelled() {
        cancellation.request();
        cleansUp();

        Conformance conformance = run(configuration("standard-seed", null));

        assertThat(conformance.status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(application.received()).extracting(Received::path).containsExactly("/api/cleanup", "/api/audit");
        assertThat(state.openBatches()).isEmpty();
    }
}

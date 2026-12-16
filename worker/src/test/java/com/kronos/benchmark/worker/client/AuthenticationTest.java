package com.kronos.benchmark.worker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.exception.ParticipantException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.node.ObjectNode;

/** The login at seed, audit and cleanup and the login at the business APIs are two independent settings. */
class AuthenticationTest {

    private static final String CLEAN = """
            {"batchId":"batch-1","status":"CLEAN","remaining":{"users":0,"reservations":0,"pendingOperations":0}}""";

    private final FakeParticipant participant = new FakeParticipant();

    @AfterEach
    void stop() {
        participant.close();
    }

    private ParticipantConfiguration configuration(String managementAuth, boolean login) {
        ObjectNode document = (ObjectNode) JsonMappers.standard().readTree(
                TestData.text(login ? "standard-seed" : "no-login"));
        ((ObjectNode) document.path("application")).put("baseUrl", participant.baseUrl());
        document.set("managementAuth", JsonMappers.standard().readTree(managementAuth));
        return new ConfigurationReader().read(document.toString()).configuration();
    }

    private static String seedAnswer(String loginHeader) {
        String login = loginHeader == null ? "" : "\"headers\":{" + loginHeader + "},";
        String expiry = loginHeader == null ? "" : "\"credentialsExpireAt\":\"2099-01-01T00:00:00Z\",";
        return "{\"batchId\":\"batch-1\"," + expiry + "\"booking\":{\"open\":true,\"date\":\"2026-12-17\",\"price\":10},"
                + "\"spaces\":[{\"spaceId\":12,\"number\":1}],\"users\":[{\"userId\":\"u1\"," + login
                + "\"data\":{\"vehicleId\":5,\"initialBalance\":100}}]}";
    }

    private static SeedPageRequest page() {
        return new SeedPageRequest("run-1", "batch-1", 0, 1, 1, 10_000, 80, Instant.EPOCH);
    }

    /** Each row: management setting, header with the key, its value, login header of the user, its value. */
    @ParameterizedTest(name = "management {0}, user login {3}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', nullValues = "-", textBlock = """
            {"type":"BEARER"}                     | authorization | Bearer secret-management-key | authorization | Bearer user-token
            {"type":"BEARER"}                     | authorization | Bearer secret-management-key | authorization | Basic dTE6cHc=
            {"type":"BEARER"}                     | authorization | Bearer secret-management-key | x-session     | user-token
            {"type":"BEARER"}                     | authorization | Bearer secret-management-key | -             | -
            {"type":"API_KEY","header":"X-Bench"} | x-bench       | secret-management-key        | authorization | Bearer user-token
            {"type":"API_KEY","header":"X-Bench"} | x-bench       | secret-management-key        | -             | -
            {"type":"NONE"}                       | -             | -                            | authorization | Bearer user-token
            {"type":"NONE"}                       | -             | -                            | authorization | Basic dTE6cHc=
            {"type":"NONE"}                       | -             | -                            | -             | -
            """)
    @DisplayName("every combination sends exactly the configured headers, and always the contract version")
    void combinations(String management, String keyHeader, String key, String loginHeader, String login) {
        ParticipantConfiguration configuration = configuration(management, loginHeader != null);
        ParticipantHttp http = new ParticipantHttp(participant.baseUrl());
        participant.answer(200, seedAnswer(loginHeader == null ? null : "\"" + loginHeader + "\":\"" + login + "\""))
                .answer(200, CLEAN)
                .answer(200, "{\"spaces\":[{\"id\":12,\"reserved\":false}]}");

        ManagementClient client = new ManagementClient(
                http, configuration, keyHeader == null ? TestData.noKey() : TestData.key());
        SeedPage seeded = client.seed(page());
        client.cleanUp("run-1", "batch-1");
        new BoardReader(http, configuration).read(new VariableContext("run-1", "batch-1", seeded.booking(),
                configuration.money()), seeded.users().getFirst());

        assertThat(participant.received()).hasSize(3);
        for (FakeParticipant.Received request : participant.received().subList(0, 2)) {
            assertThat(request.headers()).containsEntry("x-kronos-contract-version", "1")
                    .containsEntry("content-type", "application/json");
            if (keyHeader == null) {
                assertThat(request.headers()).doesNotContainKeys("authorization", "x-bench", "x-api-key");
            } else {
                assertThat(request.headers()).containsEntry(keyHeader, key);
            }
        }
        FakeParticipant.Received business = participant.received().getLast();
        assertThat(business.headers().toString()).doesNotContain(TestData.KEY);
        if (loginHeader == null) {
            assertThat(business.headers()).doesNotContainKeys("authorization", "x-session")
                    .containsEntry("x-user-id", "u1");
        } else {
            assertThat(business.headers()).containsEntry(loginHeader, login);
        }
    }

    @Test
    @DisplayName("a missing key is accepted only when the configuration says that none is needed")
    void missingKey() {
        KeySource nothing = application -> ManagementKey.load(null, Map.of());
        ParticipantHttp http = new ParticipantHttp(participant.baseUrl());

        assertThatThrownBy(() -> new ManagementClient(http, configuration("{\"type\":\"BEARER\"}", false), nothing))
                .isInstanceOf(KronosException.class).hasMessageContaining("no usable management key");
        participant.answer(200, CLEAN);
        assertThat(new ManagementClient(http, configuration("{\"type\":\"NONE\"}", false), nothing)
                .cleanUp("run-1", "batch-1").remaining().nothing()).isTrue();
    }

    @Test
    @DisplayName("an application that wants a login after all is named as the cause, and nothing is sent again")
    void unexpectedLogin() {
        participant.answer(401, "{\"code\":\"UNAUTHORIZED\",\"message\":\"no\"}");
        ManagementClient client = new ManagementClient(new ParticipantHttp(participant.baseUrl()),
                configuration("{\"type\":\"NONE\"}", true), TestData.noKey());

        assertThatThrownBy(() -> client.seed(page())).isInstanceOf(ParticipantException.class)
                .hasMessageContaining("/api/seed wants a login (HTTP 401)").hasMessageContaining("Connection");
        assertThat(participant.received()).hasSize(1);
    }
}

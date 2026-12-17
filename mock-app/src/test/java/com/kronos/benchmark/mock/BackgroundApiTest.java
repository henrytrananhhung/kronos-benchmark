package com.kronos.benchmark.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;

/** The references for accepted requests, with and without mistakes. Every audit answer is checked against the contract. */
class BackgroundApiTest {

    private static final String BATCH = "batch-1";
    private static final String NO_MISTAKE = "mock.faults=";

    /** @param setting one more setting, such as a mistake */
    private static void with(String profile, String setting, Consumer<MockClient> test) {
        try (ConfigurableApplicationContext application = new SpringApplicationBuilder(MockApplication.class)
                .profiles(profile)
                .run("--server.port=0", "--mock.management-key=" + MockClient.KEY, "--mock.processing-delay=50ms",
                        "--" + setting)) {
            test.accept(new MockClient(application.getEnvironment().getRequiredProperty("local.server.port", int.class)));
        }
    }

    private static MockClient.Answer reserve(MockClient client, JsonNode user, int space) {
        return client.post("/api/reservations",
                "{\"vehicleId\":" + user.at("/data/vehicleId").asLong() + ",\"spaceId\":" + space + "}",
                "Authorization", user.at("/headers/Authorization").asString());
    }

    private static MockClient.Answer deposit(MockClient client, JsonNode user, String key) {
        return client.post("/api/wallet/deposits", "{\"amount\":20}",
                "Authorization", user.at("/headers/Authorization").asString(), "Idempotency-Key", key);
    }

    private static JsonNode settled(MockClient client) {
        for (int i = 0; i < 100; i++) {
            JsonNode status = client.auditStatus(BATCH);
            if (status.path("settled").asBoolean()) {
                return status;
            }
            pause();
        }
        throw new AssertionError("The work never ended");
    }

    private static void pause() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static List<JsonNode> operations(MockClient client) {
        return StreamSupport.stream(
                client.auditPage(BATCH, "operations", null, 100).path("items").spliterator(), false).toList();
    }

    @Test
    @DisplayName("accepted requests are decided later, and the audit reports each with its ID")
    void asynchronous() {
        with("async", NO_MISTAKE, client -> {
            JsonNode users = client.seed(BATCH, 0, 2, 2).path("users");

            MockClient.Answer first = reserve(client, users.get(0), 7);
            MockClient.Answer second = reserve(client, users.get(1), 7);
            MockClient.Answer money = deposit(client, users.get(1), "key-1");

            assertThat(List.of(first.status(), second.status(), money.status())).containsOnly(202);
            assertThat(settled(client).at("/totals/operations").asInt()).isEqualTo(3);
            assertThat(operations(client)).extracting(item -> item.path("correlationId").asString(),
                            item -> item.path("type").asString(), item -> item.path("outcome").asString(),
                            item -> item.path("reason").asString(""))
                    .containsExactly(
                            tuple(
                                    first.body().path("requestId").asString(), "RESERVE", "SUCCESS", ""),
                            tuple(
                                    second.body().path("requestId").asString(), "RESERVE", "REJECTED", "SPACE_TAKEN"),
                            tuple("key-1", "DEPOSIT", "SUCCESS", ""));
        });
    }

    @Test
    @DisplayName("a hybrid application answers at once what is certain at once")
    void hybrid() {
        with("hybrid", NO_MISTAKE, client -> {
            JsonNode users = client.seed(BATCH, 0, 2, 2).path("users");

            assertThat(reserve(client, users.get(0), 7).status()).isEqualTo(202);
            settled(client);
            assertThat(reserve(client, users.get(1), 7).status()).isEqualTo(409);
            assertThat(deposit(client, users.get(1), "key-1").status()).isEqualTo(200);
            assertThat(settled(client).at("/totals/operations").asInt()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("cleanup fences accepted work, so nothing is stored afterwards")
    void cleanupDuringWork() {
        with("async", "mock.faults=WORK_NEVER_ENDS", client -> {
            JsonNode user = client.seed(BATCH, 0, 1, 1).path("users").get(0);
            reserve(client, user, 7);

            assertThat(client.auditStatus(BATCH).path("settled").asBoolean()).isFalse();
            assertThat(client.auditStatus(BATCH).path("outstanding").asInt()).isEqualTo(1);
            client.cleanUp(BATCH);
            assertThat(client.auditStatus(BATCH).path("settled").asBoolean()).isTrue();
        });
    }

    @ParameterizedTest(name = "{0}: {1} of {2} operations, {3} is {4}")
    @DisplayName("every mistake in the report about accepted requests is visible in the audit")
    @CsvSource({
        "LOST_OPERATION,          0, correlationId, ''",
        "WRONG_OPERATION_TYPE,    1, type,          DEPOSIT",
        "WRONG_OPERATION_USER,    1, userId,        another-user",
        "CONTRADICTING_OPERATION, 2, outcome,       SUCCESS"})
    void mistakes(String fault, int count, String field, String value) {
        with("async", "mock.faults=" + fault, client -> {
            JsonNode user = client.seed(BATCH, 0, 1, 1).path("users").get(0);
            reserve(client, user, 7);

            assertThat(settled(client).at("/totals/operations").asInt()).isEqualTo(count);
            List<JsonNode> operations = operations(client);
            assertThat(operations).hasSize(count);
            if (count > 0) {
                assertThat(operations.getFirst().path(field).asString()).isEqualTo(value);
            }
        });
    }

    @Test
    @DisplayName("an audit can be unavailable for a while or until the cleanup")
    void unavailable() {
        for (String fault : new String[] {"BUSY_AUDIT", "NO_AUDIT"}) {
            with("async", "mock.faults=" + fault, client -> {
                client.seed(BATCH, 0, 1, 1);
                String question = "{\"runId\":\"run-1\",\"batchId\":\"batch-1\",\"section\":\"status\"}";
                int[] answers = new int[3];
                for (int i = 0; i < answers.length; i++) {
                    answers[i] = client.post("/api/audit", question, "Authorization", "Bearer " + MockClient.KEY).status();
                }

                assertThat(answers).containsExactly(503, 503, fault.equals("BUSY_AUDIT") ? 200 : 503);
                client.cleanUp(BATCH);
                assertThat(client.auditStatus(BATCH).path("settled").asBoolean()).isTrue();
            });
        }
    }

    @Test
    @DisplayName("the clock of the application can differ")
    void clock() {
        with("async", "mock.clock-offset=60s", client -> {
            client.seed(BATCH, 0, 1, 1);

            assertThat(Instant.parse(client.auditStatus(BATCH).path("serverTime").asString()))
                    .isAfter(Instant.now().plusSeconds(50));
        });
    }
}

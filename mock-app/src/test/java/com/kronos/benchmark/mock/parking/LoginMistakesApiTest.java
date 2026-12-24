package com.kronos.benchmark.mock.parking;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.mock.MockApplication;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;

/** The deliberate mistakes with the login, which the login check of the worker has to find. */
class LoginMistakesApiTest {

    private static final String BATCH = "batch-1";

    /** @param stored deposits in minor units that the first user has after both requests without a valid login */
    @ParameterizedTest(name = "{0}: {1} and {2}, {3} stored")
    @CsvSource(nullValues = "none", value = {
        "none, 401, 401, 0",
        "NO_LOGIN_CHECK, 200, 200, 4000",
        "TOKEN_NOT_CHECKED, 401, 200, 2000",
        "UNCLEAR_REFUSAL, 400, 400, 0",
        "REFUSED_BUT_STORED, 401, 401, 2"})
    @DisplayName("each mistake answers and stores what its description says, and a valid login always works")
    void mistakes(String fault, int withoutLogin, int withChangedLogin, long stored) {
        try (ConfigurableApplicationContext application = new SpringApplicationBuilder(MockApplication.class)
                .run("--server.port=0", "--mock.management-key=" + MockClient.KEY,
                        "--mock.faults=" + (fault == null ? "" : fault))) {
            MockClient client = new MockClient(
                    application.getEnvironment().getRequiredProperty("local.server.port", int.class));
            JsonNode user = client.seed(BATCH, 0, 2, 2).path("users").get(1);

            assertThat(deposit(client, "X-Nothing", "").status()).isEqualTo(withoutLogin);
            assertThat(deposit(client, "Authorization", "Bearer changed").status()).isEqualTo(withChangedLogin);
            assertThat(deposit(client, "Authorization", user.at("/headers/Authorization").asString()).status())
                    .isEqualTo(200);

            JsonNode accounts = client.auditPage(BATCH, "accounts", null, 10).path("items");
            assertThat(accounts).extracting(account -> account.path("depositMinor").asLong())
                    .containsExactlyInAnyOrder(stored, 2_000L);
            assertThat(client.post("/api/seed", "{}").status()).isEqualTo(401);
        }
    }

    private static MockClient.Answer deposit(MockClient client, String header, String value) {
        return client.post("/api/wallet/deposits", "{\"amount\":20}",
                header, value, "Idempotency-Key", UUID.randomUUID().toString());
    }
}

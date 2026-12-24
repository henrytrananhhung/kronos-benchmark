package com.kronos.benchmark.mock.parking;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The reference for applications whose business APIs need no login (applicationAuth NONE). */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "mock.management-key=" + MockClient.KEY)
@ActiveProfiles("no-login")
class NoLoginApiTest {

    @LocalServerPort
    private int port;

    @Test
    @DisplayName("the seed answer has no login headers and no expiry, and still fits the contract")
    void seedWithoutLogin() {
        JsonNode answer = new MockClient(port).seed("no-login-1", 0, 2, 2);

        assertThat(answer.has("credentialsExpireAt")).isFalse();
        assertThat(answer.path("users")).hasSize(2).allSatisfy(user -> assertThat(user.has("headers")).isFalse());
    }

    @Test
    @DisplayName("a business request names its user, needs no login, and the management key stays required")
    void businessWithoutLogin() {
        MockClient client = new MockClient(port);
        JsonNode user = client.seed("no-login-2", 0, 1, 1).path("users").get(0);
        String userId = user.path("userId").asString();
        String body = "{\"vehicleId\":" + user.at("/data/vehicleId").asLong() + ",\"spaceId\":3}";

        assertThat(client.post("/api/reservations", body, "X-User-Id", userId).status()).isEqualTo(201);
        assertThat(client.get("/api/spaces", "X-User-Id", userId).status()).isEqualTo(200);
        assertThat(client.get("/api/spaces").status()).isEqualTo(401);
        assertThat(client.get("/api/spaces", "X-User-Id", "unknown").status()).isEqualTo(401);
        assertThat(client.post("/api/seed", "{}").status()).isEqualTo(401);
        assertThat(client.auditStatus("no-login-2").at("/totals/reservations").asInt()).isEqualTo(1);
        assertThat(client.cleanUp("no-login-2").path("status").asString()).isEqualTo("CLEAN");
    }

    @Test
    @DisplayName("the published seed answers with and without login fit the contract")
    void publishedSeedAnswers() throws IOException {
        for (String name : new String[] {"standard", "no-login"}) {
            try (InputStream in = getClass().getResourceAsStream("/kronos/examples/seed-responses/" + name + ".json")) {
                assertThat(in).as(name).isNotNull();
                MockClient.assertValid("SeedResponse", JsonMapper.builder().build().readTree(in));
            }
        }
    }
}

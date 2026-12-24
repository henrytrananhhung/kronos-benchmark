package com.kronos.benchmark.mock.parking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

/** The reference without any authentication (managementAuth and applicationAuth NONE). It starts without a key. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("no-auth")
class NoAuthenticationApiTest {

    @LocalServerPort
    private int port;

    @Test
    @DisplayName("seed, audit and cleanup work without a key, and every user still needs an identity")
    void withoutAnyAuthentication() {
        MockClient client = new MockClient(port);
        String batch = "no-auth-1";

        MockClient.Answer seeded = client.post("/api/seed", MockClient.seedBody(batch, 0, 2, 2));
        assertThat(seeded.status()).isEqualTo(200);
        MockClient.assertValid("SeedResponse", seeded.body());
        JsonNode users = seeded.body().path("users");
        assertThat(users).extracting(user -> user.path("userId").asString()).doesNotHaveDuplicates().hasSize(2);
        assertThat(users).allSatisfy(user -> assertThat(user.has("headers")).isFalse());

        assertThat(client.get("/api/spaces", "X-User-Id", users.get(0).path("userId").asString()).status())
                .isEqualTo(200);
        assertThat(client.get("/api/spaces").status()).isEqualTo(401);
        assertThat(client.post("/api/audit", "{\"runId\":\"run-1\",\"batchId\":\"" + batch
                + "\",\"section\":\"status\"}").body().at("/totals/accounts").asInt()).isEqualTo(2);
        assertThat(client.post("/api/cleanup", "{\"runId\":\"run-1\",\"batchId\":\"" + batch + "\"}")
                .body().path("status").asString()).isEqualTo("CLEAN");
    }
}

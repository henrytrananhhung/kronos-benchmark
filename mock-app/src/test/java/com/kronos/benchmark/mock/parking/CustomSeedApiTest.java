package com.kronos.benchmark.mock.parking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "mock.management-key=" + MockClient.KEY)
@ActiveProfiles("custom-seed")
class CustomSeedApiTest {

    private static final String SEED = "/internal/benchmark/prepare";

    @LocalServerPort
    private int port;

    @Test
    @DisplayName("the custom format has other names, an API key header and a token without prefix")
    void customFormat() {
        MockClient client = new MockClient(port);
        String body = """
                {"batch":"custom-1","page":{"from":0,"size":2,"of":2},
                 "wallet":{"openingCents":10000,"currency":"USD"},"slots":80,"loginUntil":"%s"}"""
                .formatted(MockClient.inOneHour());

        assertThat(client.post(SEED, body, "Authorization", "Bearer " + MockClient.KEY).status()).isEqualTo(401);
        MockClient.Answer answer = client.post(SEED, body, "X-Benchmark-Key", MockClient.KEY);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.body().at("/window/isOpen").asBoolean()).isTrue();
        assertThat(answer.body().path("slots")).hasSize(80);
        JsonNode account = answer.body().path("accounts").get(0);
        assertThat(account.propertyNames()).containsExactlyInAnyOrder("id", "car_id", "accessToken", "balance");
        String token = account.path("accessToken").asString();
        assertThat(client.get("/api/spaces", "Authorization", "Bearer " + token).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("the second business API refuses with HTTP 200, uses cents and text IDs, and counts a repeat once")
    void otherBusinessApi() {
        MockClient client = new MockClient(port);
        JsonNode seed = client.post(SEED, """
                {"batch":"custom-2","page":{"from":0,"size":2,"of":2},
                 "wallet":{"openingCents":10000,"currency":"USD"},"slots":80,"loginUntil":"%s"}"""
                .formatted(MockClient.inOneHour()), "X-Benchmark-Key", MockClient.KEY).body();
        String day = seed.at("/window/day").asString();
        JsonNode first = seed.path("accounts").get(0);
        JsonNode second = seed.path("accounts").get(1);

        assertThat(claim(client, first, 7, day).body().path("result").asString()).isEqualTo("OK");
        assertThat(claim(client, second, 7, day).body().path("why").asString()).isEqualTo("OCCUPIED");
        assertThat(claim(client, first, 8, day).body().path("why").asString()).isEqualTo("ONE_PER_CAR");
        assertThat(claim(client, second, 8, "2020-01-01").status()).isEqualTo(400);

        String token = first.path("accessToken").asString();
        for (int i = 0; i < 2; i++) {
            assertThat(client.post("/v2/balance/top-ups", "{\"requestId\":\"same\",\"cents\":2500}",
                    "X-Session-Token", token).status()).isEqualTo(200);
        }
        assertThat(client.get("/api/account", "X-Session-Token", token).body().path("balance").asInt())
                .isEqualTo(100 - 10 + 25);
        JsonNode lots = client.get("/v2/lots?day=" + day, "X-Session-Token", token).body().at("/data/lots");
        assertThat(lots.get(6).toString()).isEqualTo("{\"ref\":\"7\",\"state\":\"TAKEN\"}");
        assertThat(lots.get(7).path("state").asString()).isEqualTo("FREE");
    }

    @Test
    @DisplayName("the management endpoints have other addresses, and the standard ones do not exist")
    void otherManagementPaths() {
        MockClient client = new MockClient(port);
        String audit = """
                {"runId":"run-1","batchId":"custom-3","section":"status","cursor":null,"limit":10}""";
        String cleanup = """
                {"runId":"run-1","batchId":"custom-3"}""";
        String[] key = {"X-Benchmark-Key", MockClient.KEY};

        assertThat(client.post("/internal/benchmark/facts", audit, key).body().path("settled").asBoolean()).isTrue();
        assertThat(client.post("/internal/benchmark/reset", cleanup, key).body().path("status").asString())
                .isEqualTo("CLEAN");
        assertThat(client.post("/internal/benchmark/reset", cleanup).status()).isEqualTo(401);
        assertThat(client.post("/api/audit", audit, key).status()).isNotEqualTo(200);
        assertThat(client.post("/api/cleanup", cleanup, key).status()).isNotEqualTo(200);
    }

    private static MockClient.Answer claim(MockClient client, JsonNode account, int lot, String day) {
        return client.put("/v2/lots/" + lot + "/claim",
                "{\"car\":{\"id\":" + account.path("car_id") + "},\"day\":\"" + day + "\",\"confirmed\":true}",
                "X-Session-Token", account.path("accessToken").asString());
    }
}

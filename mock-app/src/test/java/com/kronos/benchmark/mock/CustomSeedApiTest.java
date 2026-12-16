package com.kronos.benchmark.mock;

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

        assertThat(client.post("/api/seed", body, "Authorization", "Bearer " + MockClient.KEY).status()).isEqualTo(401);
        MockClient.Answer answer = client.post("/api/seed", body, "X-Benchmark-Key", MockClient.KEY);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.body().at("/window/isOpen").asBoolean()).isTrue();
        assertThat(answer.body().path("slots")).hasSize(80);
        JsonNode account = answer.body().path("accounts").get(0);
        assertThat(account.propertyNames()).containsExactlyInAnyOrder("id", "car_id", "accessToken", "balance");
        String token = account.path("accessToken").asString();
        assertThat(client.get("/api/spaces", "Authorization", "Bearer " + token).status()).isEqualTo(200);
    }
}

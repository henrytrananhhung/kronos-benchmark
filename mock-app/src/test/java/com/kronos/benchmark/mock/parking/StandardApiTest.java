package com.kronos.benchmark.mock.parking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"mock.management-key=" + MockClient.KEY, "mock.ordinary-user-token=ordinary-token"})
class StandardApiTest {

    private static int counter;

    @LocalServerPort
    private int port;
    private MockClient client;
    private String batch;

    @BeforeEach
    void setUp() {
        client = new MockClient(port);
        batch = "batch-" + (100 + counter++);
    }

    @AfterEach
    void cleanUp() {
        client.cleanUp(batch);
    }

    @Test
    @DisplayName("repeating a seed page returns the same users")
    void seedIsRepeatable() {
        JsonNode first = client.seed(batch, 0, 3, 5);
        client.seed(batch, 3, 2, 5);

        assertThat(client.seed(batch, 0, 3, 5)).isEqualTo(first);
        assertThat(first.path("spaces")).hasSize(80);
        assertThat(client.auditStatus(batch).at("/totals/accounts").asInt()).isEqualTo(5);
    }

    @Test
    @DisplayName("a reservation is stored and charged once")
    void reserveAndAudit() {
        JsonNode user = client.seed(batch, 0, 1, 1).path("users").get(0);

        MockClient.Answer created = reserve(user, vehicle(user), 7);

        assertThat(created.status()).isEqualTo(201);
        JsonNode reservation = client.auditPage(batch, "reservations", null, 100).path("items").get(0);
        assertThat(reservation.path("reservationId")).isEqualTo(created.body().path("reservationId"));
        assertThat(reservation.path("spaceId").asInt()).isEqualTo(7);
        assertThat(client.auditPage(batch, "charges", null, 100).path("items")).hasSize(1);
        JsonNode account = client.auditPage(batch, "accounts", null, 100).path("items").get(0);
        assertThat(account.path("closingMinor").asLong()).isEqualTo(9_000);
        JsonNode board = client.get("/api/spaces", "Authorization", token(user)).body().path("spaces");
        assertThat(board).hasSize(80).filteredOn(space -> space.path("reserved").asBoolean()).hasSize(1);
    }

    @Test
    @DisplayName("refusals have their own error codes and store nothing")
    void refusals() {
        JsonNode users = client.seed(batch, 0, 2, 2).path("users");
        JsonNode first = users.get(0);
        JsonNode second = users.get(1);
        reserve(first, vehicle(first), 1);

        assertRefused(reserve(second, vehicle(second), 1), 409, "SPACE_ALREADY_RESERVED");
        assertRefused(reserve(first, vehicle(first), 2), 409, "VEHICLE_ALREADY_RESERVED");
        assertRefused(reserve(second, vehicle(first), 2), 403, "VEHICLE_NOT_OWNED");
        assertRefused(reserve(second, vehicle(second), 81), 404, "SPACE_NOT_FOUND");
        assertRefused(client.post("/api/reservations", "{}", "Authorization", token(second)), 400, "INVALID_REQUEST");
        assertRefused(client.post("/api/reservations", "{}", "Authorization", "Bearer wrong"), 401, "UNAUTHORIZED");
        assertThat(client.auditStatus(batch).at("/totals/reservations").asInt()).isEqualTo(1);
        assertThat(client.auditStatus(batch).at("/totals/charges").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("a repeated idempotency key deposits once")
    void depositIsIdempotent() {
        JsonNode user = client.seed(batch, 0, 1, 1).path("users").get(0);

        assertThat(deposit(user, "key-1", "25.5").status()).isEqualTo(200);
        assertThat(deposit(user, "key-1", "25.5").status()).isEqualTo(200);
        assertRefused(deposit(user, "key-1", "30"), 409, "IDEMPOTENCY_KEY_REUSED");
        assertRefused(deposit(user, "key-2", "0"), 400, "INVALID_REQUEST");
        assertRefused(deposit(user, "key-2", "1.005"), 400, "INVALID_REQUEST");

        JsonNode account = client.auditPage(batch, "accounts", null, 100).path("items").get(0);
        assertThat(account.path("depositCount").asInt()).isEqualTo(1);
        assertThat(account.path("closingMinor").asLong()).isEqualTo(12_550);
    }

    @Test
    @DisplayName("the audit can be read in small pages")
    void auditPaging() {
        client.seed(batch, 0, 5, 5);

        JsonNode first = client.auditPage(batch, "accounts", null, 2);
        JsonNode second = client.auditPage(batch, "accounts", first.path("nextCursor").asString(), 2);
        JsonNode third = client.auditPage(batch, "accounts", second.path("nextCursor").asString(), 2);

        assertThat(first.path("items")).hasSize(2);
        assertThat(second.path("items")).hasSize(2).doesNotContainAnyElementsOf(first.path("items"));
        assertThat(third.path("items")).hasSize(1);
        assertThat(third.path("nextCursor").isNull()).isTrue();
    }

    @Test
    @DisplayName("cleanup removes the batch, ends its logins and can be repeated")
    void cleanup() {
        JsonNode user = client.seed(batch, 0, 1, 1).path("users").get(0);
        reserve(user, vehicle(user), 1);

        assertThat(client.cleanUp(batch).at("/deleted/reservations").asInt()).isEqualTo(1);
        assertThat(client.cleanUp(batch).at("/deleted/users").asInt()).isZero();

        assertThat(client.auditStatus(batch).at("/totals/accounts").asInt()).isZero();
        assertThat(client.auditStatus(batch).path("settled").asBoolean()).isTrue();
        assertRefused(reserve(user, vehicle(user), 1), 401, "UNAUTHORIZED");
        assertRefused(seedAnswer(MockClient.seedBody(batch, 0, 1, 1)), 409, "BATCH_CLOSED");
    }

    @Test
    @DisplayName("a batch does not touch other reservations, and is refused while they are in the way")
    void batchesAreIsolated() {
        String other = batch + "-other";
        JsonNode user = client.seed(batch, 0, 1, 1).path("users").get(0);
        client.seed(other, 0, 1, 1);
        reserve(user, vehicle(user), 1);

        assertThat(client.auditStatus(other).path("otherReservationsOnTargetDate").asInt()).isEqualTo(1);
        client.cleanUp(other);

        assertThat(client.auditStatus(batch).at("/totals/reservations").asInt()).isEqualTo(1);
        assertRefused(seedAnswer(MockClient.seedBody(batch + "-late", 0, 1, 1)), 409, "SPACES_NOT_FREE");
        assertThat(client.get("/api/account", "Authorization", "Bearer ordinary-token").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("management and user logins are separate")
    void separateLogins() {
        JsonNode user = client.seed(batch, 0, 1, 1).path("users").get(0);
        String body = MockClient.seedBody(batch, 0, 1, 1);

        assertRefused(client.post("/api/seed", body), 401, "UNAUTHORIZED");
        assertRefused(client.post("/api/seed", body, "Authorization", "Bearer wrong"), 401, "UNAUTHORIZED");
        assertRefused(client.post("/api/cleanup", "{}", "Authorization", token(user)), 401, "UNAUTHORIZED");
        assertRefused(client.get("/api/spaces", "Authorization", "Bearer " + MockClient.KEY), 401, "UNAUTHORIZED");
        assertThat(client.get("/actuator/health").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("a seed request that does not make sense is refused")
    void badSeedRequests() {
        client.seed(batch, 0, 1, 5);

        assertRefused(seedAnswer(MockClient.seedBody(batch, 4, 2, 5)), 400, "INVALID_REQUEST");
        assertRefused(seedAnswer(MockClient.seedBody(batch, 0, 1, 6)), 409, "BATCH_MISMATCH");
        assertRefused(seedAnswer(MockClient.seedBody(batch, 0, 1, 5).replace("USD", "EUR")), 400, "INVALID_REQUEST");
        assertRefused(seedAnswer("not json"), 400, "INVALID_REQUEST");
    }

    private MockClient.Answer seedAnswer(String body) {
        return client.post("/api/seed", body, "Authorization", "Bearer " + MockClient.KEY);
    }

    private MockClient.Answer reserve(JsonNode user, long vehicleId, int spaceId) {
        return client.post("/api/reservations",
                "{\"vehicleId\":" + vehicleId + ",\"spaceId\":" + spaceId + "}", "Authorization", token(user));
    }

    private MockClient.Answer deposit(JsonNode user, String key, String amount) {
        return client.post("/api/wallet/deposits", "{\"amount\":" + amount + "}",
                "Authorization", token(user), "Idempotency-Key", key);
    }

    private static void assertRefused(MockClient.Answer answer, int status, String code) {
        assertThat(answer.status()).as("%s", answer.body()).isEqualTo(status);
        assertThat(answer.code()).isEqualTo(code);
        MockClient.assertValid("Error", answer.body());
    }

    private static String token(JsonNode user) {
        return user.at("/headers/Authorization").asString();
    }

    private static long vehicle(JsonNode user) {
        return user.at("/data/vehicleId").asLong();
    }
}

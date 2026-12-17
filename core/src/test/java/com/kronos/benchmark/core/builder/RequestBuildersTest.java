package com.kronos.benchmark.core.builder;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.Examples;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

class RequestBuildersTest {

    private static final UUID OPERATION = UUID.fromString("9b2e0000-0000-4000-8000-000000000001");
    private static final Booking BOOKING = new Booking(true, LocalDate.of(2026, 12, 17), 1_000);

    private static Operation api(ParticipantConfiguration configuration, BenchmarkOperation operation) {
        return configuration.operations().get(operation);
    }

    @Test
    void buildsTheReservationFromUserAndSpace() {
        ParticipantConfiguration configuration = Examples.configuration("standard-seed");

        PreparedRequest request = new BusinessRequestBuilder(api(configuration, ParkingBenchmark.RESERVE)).build(
                context(configuration).space(new SeededSpace(JsonNodeFactory.instance.numberNode(12), 12, object())));

        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/api/reservations");
        assertThat(request.body()).isEqualTo("{\"vehicleId\":2001,\"spaceId\":12}");
        assertThat(request.headers()).isEmpty();
    }

    @Test
    void buildsTheDepositWithItsOperationId() {
        ParticipantConfiguration configuration = Examples.configuration("standard-seed");

        PreparedRequest request =
                new BusinessRequestBuilder(api(configuration, ParkingBenchmark.DEPOSIT)).build(context(configuration).deposit(2_550));

        assertThat(request.body()).isEqualTo("{\"amount\":25.5}");
        assertThat(request.headers()).isEqualTo(Map.of("Idempotency-Key", OPERATION.toString()));
    }

    @Test
    void buildsNestedBodiesTextAmountsAndQueries() {
        ParticipantConfiguration configuration = Examples.configuration("asynchronous");

        assertThat(new BusinessRequestBuilder(api(configuration, ParkingBenchmark.RESERVE)).build(context(configuration)
                .space(new SeededSpace(JsonNodeFactory.instance.stringNode("A-7"), 7, object()))).body())
                .isEqualTo("{\"slot\":{\"id\":\"A-7\"},\"plates\":[\"59A-123 45\"]}");
        assertThat(new BusinessRequestBuilder(api(configuration, ParkingBenchmark.DEPOSIT))
                .build(context(configuration).deposit(250_000)).body())
                .isEqualTo("{\"money\":{\"value\":\"250000\",\"currency\":\"VND\"}}");
        assertThat(new BusinessRequestBuilder(api(configuration, ParkingBenchmark.READ_SPACES)).build(context(configuration)))
                .isEqualTo(new PreparedRequest("GET", "/zones/all/slots?day=2026-12-17&size=80", Map.of(), null));
    }

    @Test
    void writesSeedRequestsInBothFormats() {
        SeedPageRequest page = new SeedPageRequest(
                "run-1", "run-1-trial", 250, 50, 300, 10_000, 80, Instant.parse("2026-12-16T11:15:00Z"));

        assertThat(new SeedRequestBuilder(Examples.configuration("standard-seed")).build(page).toString()).isEqualTo(
                "{\"runId\":\"run-1\",\"batchId\":\"run-1-trial\",\"offset\":250,\"count\":50,\"totalUsers\":300,"
                        + "\"initialBalance\":100,\"currency\":\"USD\",\"requiredSpaces\":80,"
                        + "\"credentialsValidUntil\":\"2026-12-16T11:15:00Z\"}");
        assertThat(new SeedRequestBuilder(Examples.configuration("custom-seed")).build(page).toString()).isEqualTo(
                "{\"batch\":\"run-1-trial\",\"page\":{\"from\":250,\"size\":50,\"of\":300},"
                        + "\"wallet\":{\"openingCents\":10000,\"currency\":\"USD\"},\"slots\":80,"
                        + "\"loginUntil\":\"2026-12-16T11:15:00Z\"}");
    }

    private static VariableContext context(ParticipantConfiguration configuration) {
        ObjectNode data = object().put("vehicleId", 2001).put("plate", "59A-123 45");
        SeededUser user = new SeededUser("1001", Map.of("Authorization", "Bearer secret"), data, 10_000);
        return new VariableContext("run-1", "run-1-trial", BOOKING, configuration.money()).user(user).operation(OPERATION);
    }

    private static ObjectNode object() {
        return JsonNodeFactory.instance.objectNode();
    }
}

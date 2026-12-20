package com.kronos.benchmark.worker.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

class PlanWriterTest {

    private static final Workload WORKLOAD = Workload.trial(5, 10, 2, 5, 5);

    @TempDir
    private Path directory;

    private List<PlannedOperation> write(String example, SeededBatch batch) {
        RunSpec spec = new RunSpec("1", ParkingBenchmark.DEFINITION, "run-a", Instant.EPOCH, Preset.TRIAL, 1, 10_000,
                Limits.PROPOSED, List.of(WORKLOAD), JsonMappers.standard().createObjectNode());
        List<PlannedOperation> plan =
                new OperationPlanner(spec.batchId(WORKLOAD), WORKLOAD, ParkingBenchmark.OPERATIONS, 1_000,
                        spec.randomSeed()).plan();
        new PlanWriter(TestData.configuration(example), ParkingBenchmark.OPERATIONS,
                List.of("169.254.0.0/16"), directory)
                .write(spec, WORKLOAD, batch, plan);
        return plan;
    }

    /** First plan line of one kind: name, user, path, body. */
    private JsonNode firstLine(String operation) throws IOException {
        return Files.readAllLines(directory.resolve("plan.txt")).stream()
                .map(line -> JsonMappers.standard().readTree(line))
                .filter(line -> line.get(0).asString().equals(operation))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("the plan has one complete request per operation and no login data")
    void standard() throws IOException {
        List<PlannedOperation> plan = write("standard-seed", TestData.batch(5, 80));

        assertThat(Files.readAllLines(directory.resolve("plan.txt"))).hasSameSizeAs(plan);
        assertThat(Files.readString(directory.resolve("plan.txt"))).doesNotContain("token-of-", "Authorization");
        assertThat(Files.readAllLines(directory.resolve("users.txt"))).hasSize(5)
                .first().isEqualTo("{\"Authorization\":\"Bearer token-of-1\"}");

        JsonNode reserve = firstLine("reserve");
        PlannedOperation planned = plan.stream().filter(item -> item.space() >= 0).findFirst().orElseThrow();
        assertThat(reserve.get(2).asString()).isEqualTo("/api/reservations");
        assertThat(reserve.get(3).asString()).as("the body keeps a 64-bit number exactly").isEqualTo(
                "{\"vehicleId\":" + (9_000_000_000_000_000_001L + planned.user())
                        + ",\"spaceId\":" + (planned.space() + 1) + "}");
    }

    @Test
    @DisplayName("another configuration gives other paths, names, types and methods with the same code")
    void customApi() throws IOException {
        List<PlannedOperation> plan = write("custom-api", TestData.batch(5, 80));
        PlannedOperation reserve = plan.stream().filter(item -> item.space() >= 0).findFirst().orElseThrow();
        PlannedOperation deposit = plan.stream().filter(item -> item.amountMinor() > 0).findFirst().orElseThrow();

        assertThat(firstLine("reserve").get(2).asString()).isEqualTo("/v2/lots/" + (reserve.space() + 1) + "/claim");
        assertThat(firstLine("reserve").get(3).asString()).contains("\"day\":\"2026-12-17\"", "\"confirmed\":true");
        assertThat(firstLine("deposit").get(3).asString())
                .contains("\"cents\":" + deposit.amountMinor(), "\"requestId\":\"" + deposit.uuid() + "\"");
        assertThat(firstLine("spaces").get(2).asString()).isEqualTo("/v2/lots?day=2026-12-17");
        JsonNode settings = JsonMappers.standard().readTree(Files.readString(directory.resolve("settings.json")));
        assertThat(settings.at("/operations/reserve/method").asString()).isEqualTo("PUT");
        assertThat(settings.path("blockedRanges").get(0).asString()).isEqualTo("169.254.0.0/16");
    }

    @Test
    @DisplayName("a template header with the name of a login header is refused")
    void loginHeaderConflict() {
        SeededBatch normal = TestData.batch(5, 80);
        List<SeededUser> users = normal.users().stream().map(user -> new SeededUser(user.userId(),
                Map.of("idempotency-key", "login-" + user.userId()), user.data(), user.initialBalanceMinor())).toList();

        assertThatThrownBy(() -> write("standard-seed", new SeededBatch(normal.booking(), normal.spaces(), users)))
                .isInstanceOf(KronosException.class)
                .hasMessageContaining("Idempotency-Key")
                .hasMessageNotContaining("login-");
        assertThat(directory).isEmptyDirectory();
    }
}

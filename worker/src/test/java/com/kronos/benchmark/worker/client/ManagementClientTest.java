package com.kronos.benchmark.worker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.CleanupResponse;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.exception.ParticipantException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ManagementClientTest {

    private static final String CLEAN = """
            {"batchId":"batch-1","status":"CLEAN","remaining":{"users":0,"reservations":0,"pendingOperations":0}}""";

    private final FakeParticipant participant = new FakeParticipant();
    private final ManagementClient client = new ManagementClient(new ParticipantHttp(participant.baseUrl()),
            TestData.configuration("standard-seed", participant.baseUrl()), TestData.key());

    @AfterEach
    void stop() {
        participant.close();
    }

    private static String page(String items, String cursor) {
        return "{\"batchId\":\"batch-1\",\"section\":\"charges\",\"items\":[" + items + "],\"nextCursor\":" + cursor
                + "}";
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    @DisplayName("short problems are repeated")
    void retry(int status) {
        participant.answer(status, "").answer(200, CLEAN);

        assertThat(client.cleanUp("run-1", "batch-1").status()).isEqualTo(CleanupResponse.Status.CLEAN);
        assertThat(participant.received()).hasSize(2)
                .allMatch(request -> request.authorization().equals("Bearer " + TestData.KEY));
    }

    @Test
    @DisplayName("a wrong key is reported at once")
    void wrongKey() {
        participant.answer(401, "{\"code\":\"X\",\"message\":\"no\"}");

        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1")).isInstanceOf(ParticipantException.class)
                .hasMessage("/api/cleanup refused the management key (HTTP 401)");
        assertThat(participant.received()).hasSize(1);
    }

    @Test
    @DisplayName("the key is removed when the application repeats it in an error")
    void keyInError() {
        participant.answer(400, "{\"code\":\"BAD\",\"message\":\"key " + TestData.KEY + " is odd\"}");

        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1")).hasMessage(
                "/api/cleanup answered with HTTP 400: BAD key *** is odd");
    }

    @Test
    @DisplayName("a redirect is not followed, so the key goes nowhere else")
    void redirect() {
        try (FakeParticipant other = new FakeParticipant().answer(200, CLEAN)) {
            participant.answer(307, "", Map.of("Location", other.baseUrl() + "/api/cleanup"));

            assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1")).hasMessageContaining("HTTP 307");
            assertThat(other.received()).isEmpty();
        }
    }

    @Test
    @DisplayName("configured paths are used for seed, audit and cleanup, below the base URL")
    void configuredPaths() {
        ManagementClient custom = new ManagementClient(new ParticipantHttp(participant.baseUrl() + "/bench/"),
                TestData.configuration("custom-seed", participant.baseUrl()), TestData.key());
        participant.answer(400, "{}");

        assertThatThrownBy(() -> custom.seed(new SeedPageRequest("run-1", "batch-1", 0, 1, 1, 100, 80, Instant.EPOCH)))
                .hasMessageContaining("/internal/benchmark/prepare answered with HTTP 400");
        assertThatThrownBy(() -> custom.auditStatus("run-1", "batch-1")).isInstanceOf(ParticipantException.class);
        assertThatThrownBy(() -> custom.cleanUp("run-1", "batch-1")).isInstanceOf(ParticipantException.class);

        assertThat(participant.received()).extracting(FakeParticipant.Received::path).containsExactly(
                "/bench/internal/benchmark/prepare", "/bench/internal/benchmark/facts",
                "/bench/internal/benchmark/reset");
    }

    @Test
    @DisplayName("all pages of a section are read")
    void pages() {
        participant.answer(200, page("{\"chargeId\":1,\"userId\":5,\"reservationId\":\"r1\",\"amountMinor\":1000}",
                        "\"next\""))
                .answer(200, page("{\"chargeId\":2,\"userId\":6,\"reservationId\":null,\"amountMinor\":1000}", "null"));

        assertThat(client.auditSection("run-1", "batch-1", AuditSection.CHARGES, AuditCharge.class)).containsExactly(
                new AuditCharge("1", "5", "r1", 1_000), new AuditCharge("2", "6", null, 1_000));
        assertThat(participant.received().getLast().body()).contains("\"cursor\":\"next\"");
    }

    @Test
    @DisplayName("a repeated cursor does not lead to an endless loop")
    void repeatedCursor() {
        participant.answer(200, page("", "\"same\""));

        assertThatThrownBy(() -> client.auditSection("run-1", "batch-1", AuditSection.CHARGES, AuditCharge.class))
                .hasMessageContaining("repeats a cursor");
    }

    @ParameterizedTest
    @CsvSource({"REJECTED, DECLINED", "DEPOSIT, TOP_UP", "'\"Q-1\"', 7001"})
    @DisplayName("an accepted request reported with an unknown outcome or type, or a number as its ID, is refused")
    void unknownWordsInOperations(String known, String unknown) {
        String page = """
                {"batchId":"batch-1","section":"operations","nextCursor":null,"items":[{"correlationId":"Q-1",
                "type":"DEPOSIT","userId":5,"outcome":"REJECTED","completedAt":"2026-12-16T10:16:40Z"}]}""";
        participant.answer(200, page).answer(200, page.replace(known, unknown));

        assertThat(client.auditSection("run-1", "batch-1", AuditSection.OPERATIONS, AuditOperation.class)).hasSize(1);
        assertThatThrownBy(() ->
                client.auditSection("run-1", "batch-1", AuditSection.OPERATIONS, AuditOperation.class))
                .hasMessageContaining("The audit answer breaks the contract at");
    }

    @Test
    @DisplayName("an answer with several faults names the first one and says how many more there are")
    void severalFaults() {
        participant.answer(200, "{\"batchId\":\"batch-1\",\"status\":\"CLEAN\"}")
                .answer(200, "{\"batchId\":\"batch-1\",\"status\":\"DONE\"}");

        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1"))
                .hasMessageStartingWith("The cleanup answer breaks the contract at ").hasMessageNotContaining("more)");
        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1"))
                .hasMessageStartingWith("The cleanup answer breaks the contract at ").hasMessageEndingWith("(and 1 more)");
    }

    @Test
    @DisplayName("answers for another batch, without required fields or without JSON are refused")
    void brokenAnswers() {
        participant.answer(200, CLEAN.replace("batch-1", "batch-2"))
                .answer(200, "{\"batchId\":\"batch-1\",\"status\":\"CLEAN\"}")
                .answer(200, "<html>" + TestData.KEY);

        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1")).hasMessageContaining("another batch");
        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1")).hasMessageContaining("breaks the contract");
        assertThatThrownBy(() -> client.cleanUp("run-1", "batch-1"))
                .hasMessage("/api/cleanup answered with invalid JSON");
    }
}

package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.result.CleanupResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A batch counts as removed only when both the cleanup and the audit say so. */
class BatchCleanerTest {

    private final FakeParticipant application = new FakeParticipant();

    @AfterEach
    void stop() {
        application.close();
    }

    private CleanupResult clean() {
        return new BatchCleaner(Participant.connect(TestData.configuration("standard-seed", application.baseUrl()),
                TestData.key(), TestData.LOCAL_TARGETS).management()).clean("run-1", "batch-1");
    }

    private static String cleanup(String status, int users) {
        return "{\"batchId\":\"batch-1\",\"status\":\"" + status + "\",\"remaining\":{\"users\":" + users
                + ",\"reservations\":0,\"pendingOperations\":0}}";
    }

    private static String audit(int outstanding, int reservations) {
        return """
                {"batchId":"batch-1","section":"status","settled":%s,"outstanding":%d,
                 "snapshotAt":"2026-12-16T10:00:00Z","serverTime":"2026-12-16T10:00:00Z","targetDate":null,
                 "priceMinor":null,"currency":null,
                 "totals":{"reservations":%d,"charges":0,"accounts":0,"operations":0},
                 "otherReservationsOnTargetDate":0,"evidence":{"charges":"TRANSACTIONS","balances":"AVAILABLE"}}"""
                .formatted(outstanding == 0, outstanding, reservations);
    }

    @Test
    @DisplayName("the cleanup is repeated while the application is still working")
    void waits() {
        application.answer(200, cleanup("IN_PROGRESS", 3)).answer(200, cleanup("CLEAN", 0)).answer(200, audit(0, 0));

        assertThat(clean().confirmed()).isTrue();
        assertThat(application.received()).hasSize(3);
    }

    @Test
    @DisplayName("CLEAN with remaining data is not believed")
    void remaining() {
        application.answer(200, cleanup("CLEAN", 1));

        assertThat(clean().confirmed()).isFalse();
    }

    @Test
    @DisplayName("CLEAN is not believed when the audit still shows data")
    void auditShowsData() {
        application.answer(200, cleanup("CLEAN", 0)).answer(200, audit(0, 2));

        assertThat(clean()).isEqualTo(
                new CleanupResult(false, "The cleanup answered CLEAN, but the audit still shows data or work"));
    }

    @Test
    @DisplayName("CLEAN is not believed when the audit still shows open work")
    void auditShowsWork() {
        application.answer(200, cleanup("CLEAN", 0)).answer(200, audit(1, 0));

        assertThat(clean().confirmed()).isFalse();
    }

    @Test
    @DisplayName("a failing cleanup is reported, not thrown")
    void refused() {
        application.answer(403, "");

        assertThat(clean()).isEqualTo(
                new CleanupResult(false, "/api/cleanup refused the management key (HTTP 403)"));
    }
}

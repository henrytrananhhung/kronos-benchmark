package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.client.ParticipantHttp;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.Cancellation;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AuditCollectorTest {

    /** Enough for a call inside one computer, and less than the pause before a repeated call. */
    private static final Duration EXACT = Duration.ofMillis(250);

    private final FakeParticipant participant = new FakeParticipant();
    private final AuditCollector collector = new AuditCollector(new ManagementClient(
            new ParticipantHttp(participant.baseUrl()), TestData.configuration("standard-seed", participant.baseUrl()),
            TestData.key()), new Cancellation());

    @AfterEach
    void stop() {
        participant.close();
    }

    private void status(boolean settled, int outstanding, Duration clockAhead) {
        participant.answer(() -> """
                {"batchId":"batch-1","section":"status","settled":%s,"outstanding":%d,
                 "snapshotAt":"2026-12-16T10:00:00Z","serverTime":"%s","targetDate":null,
                 "priceMinor":null,"currency":null,
                 "totals":{"reservations":0,"charges":0,"accounts":0,"operations":0},
                 "otherReservationsOnTargetDate":0,"evidence":{"charges":"TRANSACTIONS","balances":"AVAILABLE"}}"""
                .formatted(settled, outstanding, Instant.now().plus(clockAhead)));
    }

    private void emptySections() {
        for (String section : new String[] {"reservations", "charges", "accounts", "operations"}) {
            participant.answer(200, "{\"batchId\":\"batch-1\",\"section\":\"" + section
                    + "\",\"items\":[],\"nextCursor\":null}");
        }
    }

    private AuditFacts collect(Duration timeout) {
        return collector.collect("run-1", "batch-1", timeout);
    }

    @Test
    @DisplayName("refused calls before the answer do not falsify the difference of the clocks")
    void refusedCalls() {
        participant.answer(503, "").answer(503, "");
        status(true, 0, Duration.ofSeconds(60));
        emptySections();

        assertThat(collect(Duration.ofSeconds(10)).clockDifference()).isCloseTo(Duration.ofSeconds(60), EXACT);
    }

    @Test
    @DisplayName("a status that says finished and open at the same time is asked again")
    void contradictionDisappears() {
        status(true, 5, Duration.ZERO);
        status(true, 0, Duration.ZERO);
        emptySections();

        assertThat(collect(Duration.ofSeconds(30)).status().outstanding()).isZero();
    }

    @Test
    @DisplayName("the settlement is the elapsed time until nothing was open")
    void settlement() {
        status(false, 3, Duration.ZERO);
        status(true, 0, Duration.ZERO);
        emptySections();

        assertThat(collect(Duration.ofSeconds(30)).settlement()).isBetween(Duration.ofMillis(900), Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("an application that never finishes has no settlement, and waiting ends after the allowed time")
    void neverSettled() {
        status(false, 3, Duration.ZERO);

        AuditFacts facts = collect(Duration.ofSeconds(1));

        assertThat(facts.settlement()).isNull();
        assertThat(facts.status().settled()).isFalse();
        assertThat(participant.received()).hasSizeBetween(2, 3);
    }

    @Test
    @DisplayName("a status that keeps contradicting itself is used, but never counts as settled")
    void contradictionStays() {
        for (int i = 0; i < 6; i++) {
            status(true, 5, Duration.ZERO);
        }
        emptySections();

        AuditFacts facts = collect(Duration.ofSeconds(60));

        assertThat(facts.settlement()).isNull();
        assertThat(facts.status().outstanding()).isEqualTo(5);
        assertThat(participant.received()).hasSize(10);
    }
}

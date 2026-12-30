package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.FinalOutcome;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.plan.OperationPlanner;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class EvidenceBuilderTest {

    private static final long START = 10_000;
    /** 9 warm-up reads, then 20 operations. */
    private static final Workload TRIAL = new Workload("trial", WorkloadType.SUSTAINED, 5, 80, 10, 2, 1, 10, 5, 5, null);

    private final SeededBatch batch = TestData.batch(5, 80);
    private final List<PlannedOperation> plan =
            new OperationPlanner("batch-1", TRIAL, ParkingBenchmark.OPERATIONS, 1_000, 1).plan();

    private static OperationRecord record(int index, long sent, Outcome outcome, String correlationId) {
        return new OperationRecord(index, sent, sent + 10, 200, outcome, null, 10, correlationId, 0);
    }

    private static LoadResult load(OperationRecord... records) {
        return new LoadResult(START, List.of(records), 0, null, null, null);
    }

    private List<Attempt> attempts(String example, AuditFacts audit, OperationRecord... records) {
        return new EvidenceBuilder(TestData.configuration(example), TRIAL, batch)
                .attempts(plan, load(records), audit);
    }

    @Test
    @DisplayName("an index without a record below the highest one has an unknown outcome, higher ones were not sent")
    void gaps() {
        List<Attempt> attempts = attempts("standard-seed", null,
                record(0, START - 500, Outcome.SUCCESS, null), record(2, START + 5, Outcome.SUCCESS, null));

        assertThat(attempts).extracting(Attempt::outcome)
                .containsExactly(Outcome.SUCCESS, Outcome.UNKNOWN, Outcome.SUCCESS);
        assertThat(attempts.get(1).uncertain()).isTrue();
    }

    @Test
    @DisplayName("the real send time decides what was measured, because drops in the warm-up move indexes forward")
    void measured() {
        List<Attempt> attempts = attempts("standard-seed", null,
                record(0, START - 1, Outcome.SUCCESS, null), record(1, START, Outcome.SUCCESS, null));

        assertThat(attempts).extracting(Attempt::measured).containsExactly(false, true);
    }

    @Test
    @DisplayName("operations after the measured part are verified, but do not count as delivered load")
    void afterTheEnd() {
        long end = START + TRIAL.durationSeconds() * 1_000L;
        List<Attempt> attempts = attempts("standard-seed", null, record(0, end - 1, Outcome.SUCCESS, null),
                record(1, end + 2, Outcome.SUCCESS, null), record(2, end + 500, Outcome.SUCCESS, null));

        assertThat(attempts).extracting(Attempt::measured).as("2 ms late is still the last arrival")
                .containsExactly(true, true, false);
    }

    @Test
    @DisplayName("repeated and unknown indexes are counted, and the first record of an index is used")
    void invalidIndexes() {
        OperationRecord[] records = {
            record(0, 1, Outcome.SUCCESS, null), record(0, 2, Outcome.CAPACITY_ERROR, null),
            record(-1, 3, Outcome.SUCCESS, null), record(plan.size(), 4, Outcome.SUCCESS, null)};

        assertThat(EvidenceBuilder.invalidIndexes(plan, load(records))).isEqualTo(3);
        assertThat(attempts("standard-seed", null, records))
                .singleElement().extracting(Attempt::outcome).isEqualTo(Outcome.SUCCESS);
    }

    @Test
    @DisplayName("the audit decides about PENDING, on our clock, and an unexplained one stays open")
    void pending() {
        int reserve = plan.stream().filter(item -> item.type() == ParkingBenchmark.RESERVE).findFirst().orElseThrow()
                .index();
        PlannedOperation sent = plan.get(reserve);
        String user = batch.users().get(sent.user()).userId();
        String space = batch.spaces().get(sent.space()).key();
        AuditFacts audit = TestData.facts(null, Duration.ofSeconds(5), List.of(
                background("job-0", user, space, FinalOutcome.SUCCESS, null),
                background("job-1", user, space, FinalOutcome.REJECTED, "SPACE_TAKEN"),
                background("job-2", user, space, FinalOutcome.FAILED, null)));

        List<Attempt> last = IntStream.range(0, 4).mapToObj(i -> attempts(
                "asynchronous", audit, record(reserve, START, Outcome.PENDING, "job-" + i)).getLast()).toList();

        assertThat(last).extracting(Attempt::outcome).containsExactly(
                Outcome.SUCCESS, Outcome.REJECTED, Outcome.TECHNICAL_ERROR, Outcome.PENDING);
        assertThat(last.get(1).reason()).isEqualTo(RejectionReason.SPACE_TAKEN);
        assertThat(last.get(0).finalMillis()).isEqualTo(START + 1_000);
        assertThat(last.get(3).finalMillis()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"space_taken", "SOLD_OUT"})
    @DisplayName("a refusal in the background without a reason that Kronos knows counts as OTHER")
    void unknownReason(String reason) {
        PlannedOperation sent = plan.stream().filter(item -> item.type() == ParkingBenchmark.RESERVE).findFirst()
                .orElseThrow();
        AuditFacts audit = TestData.facts(null, Duration.ofSeconds(5), List.of(background("job-1",
                batch.users().get(sent.user()).userId(), batch.spaces().get(sent.space()).key(),
                FinalOutcome.REJECTED, reason)));

        Attempt attempt = attempts("asynchronous", audit, record(sent.index(), START, Outcome.PENDING, "job-1"))
                .getLast();

        assertThat(attempt.outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(attempt.reason()).isEqualTo(RejectionReason.OTHER);
    }

    private static AuditOperation background(
            String id, String user, String space, FinalOutcome outcome, String reason) {
        // The application's clock is 5 seconds ahead.
        return new AuditOperation(id, "RESERVE", user, space, null, outcome, reason, null,
                Instant.ofEpochMilli(START + 6_000));
    }
}

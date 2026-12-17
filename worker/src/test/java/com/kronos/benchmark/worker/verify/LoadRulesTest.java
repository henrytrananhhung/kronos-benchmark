package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.Check.Status;
import com.kronos.benchmark.worker.result.Latency;
import com.kronos.benchmark.worker.result.Metrics;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Rules that need many operations: race totals, pace and the numbers of the report. */
class LoadRulesTest {

    /** @param ended answer time in milliseconds after the operation was sent */
    private static Attempt read(int index, long sentAfterStart, long ended) {
        long sent = Scenario.START + sentAfterStart;
        return new Attempt(new PlannedOperation(index, ParkingBenchmark.READ_SPACES, 0, -1, 0, new UUID(0, index)),
                new OperationRecord(index, sent, sent + ended, 200, Outcome.SUCCESS, null, ended, null, 0),
                "u1", null, null, Outcome.SUCCESS, null, sent + ended, true);
    }

    @ParameterizedTest(name = "answers become {0} ms slower per second: {1}")
    @CsvSource({"0, PASS", "5, PASS", "20, FAIL"})
    @DisplayName("a constant delay passes, growing open work does not")
    void pace(int slowerPerSecond, Status expected) {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("trial", Workload.Type.SUSTAINED, 3, 3, 10, 180, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        IntStream.range(0, 1_800).forEach(i ->
                scenario.attempts.add(read(i, i * 100L, 10_000 + (long) slowerPerSecond * i / 10)));

        Check pace = check(scenario, "performance.keeps-pace");

        assertThat(pace.status()).as(pace.actual()).isEqualTo(expected);
    }

    @Test
    @DisplayName("a race needs one winner per space and business refusals for everybody else")
    void raceTotal() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("race", Workload.Type.RACE, 4, 2, null, null, 0, null, 4, 4, null);
        scenario.attempts.clear();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s2", Outcome.SUCCESS, null, "r2");
        scenario.reserve(2, "u3", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        scenario.reserve(3, "u4", "s2", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(Status.PASS);
        assertThat(check(scenario, "performance.load-delivered").status()).isEqualTo(Status.PASS);

        scenario.reserve(3, "u4", "s2", Outcome.CAPACITY_ERROR, null, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(Status.FAIL);

        scenario.attempts.removeLast();
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(Status.INCOMPLETE);
        assertThat(check(scenario, "performance.load-delivered").status()).isEqualTo(Status.INVALID);
    }

    /** 10 operations per second for 180 seconds, half of them accepted for later and finished after the given time. */
    private static Scenario accepting(LongFunction<Long> finishedAfter) {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("trial", Workload.Type.SUSTAINED, 3, 3, 10, 180, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        IntStream.range(0, 1_800).forEach(i -> {
            Attempt read = read(i, i * 100L, 5);
            Long after = finishedAfter.apply(i);
            OperationRecord accepted = new OperationRecord(
                    i, read.record().sentMillis(), read.record().sentMillis() + 5, 202, Outcome.PENDING, null, 5, "job-" + i, 0);
            scenario.attempts.add(i % 2 == 0 ? read : new Attempt(read.operation(), accepted, "u1", null, "job-" + i,
                    after == null ? Outcome.PENDING : Outcome.SUCCESS, null,
                    after == null ? null : accepted.sentMillis() + after, true));
        });
        return scenario;
    }

    @Test
    @DisplayName("accepted operations without an outcome are missing evidence, not proven errors")
    void servedWithoutOutcome() {
        Scenario scenario = accepting(i -> null);
        assertThat(check(scenario, "performance.served").status()).isEqualTo(Status.INCOMPLETE);

        // 11 errors in one block of 100 are more than the tolerance, whatever the open operations turn out to be.
        for (int i = 0; i < 22; i += 2) {
            Attempt read = scenario.attempts.get(i);
            scenario.attempts.set(i, new Attempt(read.operation(), read.record(), "u1", null, null,
                    Outcome.TECHNICAL_ERROR, null, read.finalMillis(), true));
        }
        assertThat(check(scenario, "performance.served").status()).isEqualTo(Status.FAIL);
    }

    @Test
    @DisplayName("growth of open work is judged only as far as the completion times prove it")
    void paceWithUnknownTimes() {
        assertThat(check(accepting(i -> 2_000L), "performance.keeps-pace").status()).isEqualTo(Status.PASS);
        assertThat(check(accepting(i -> null), "performance.keeps-pace").status()).isEqualTo(Status.INCOMPLETE);
        // Work that takes longer and longer is proven by the known times, although 1 of 100 is unknown.
        Scenario growing = accepting(i -> i % 100 == 1 ? null : 60 * i);
        assertThat(check(growing, "performance.keeps-pace").status()).isEqualTo(Status.FAIL);
        // The few unknown ones could not break the rule even if they never ended.
        assertThat(check(accepting(i -> i % 400 == 1 ? null : 2_000L), "performance.keeps-pace").status())
                .isEqualTo(Status.PASS);
    }

    @Test
    @DisplayName("a race with an open request is undecided, unless the known answers already break the rule")
    void raceWithOpenRequest() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("race", Workload.Type.RACE, 4, 2, null, null, 0, null, 4, 4, null);
        scenario.attempts.clear();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s2", Outcome.SUCCESS, null, "r2");
        scenario.reserve(2, "u3", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        scenario.acceptReservation(3, "u4", "s2", Outcome.PENDING, null, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(Status.INCOMPLETE);

        scenario.reserve(2, "u3", "s1", Outcome.CAPACITY_ERROR, null, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(Status.FAIL);

        scenario.reserve(2, "u3", "s1", Outcome.SUCCESS, null, "r3");
        assertThat(check(scenario, "reservation.race-total").status()).as("3 winners for 2 spaces")
                .isEqualTo(Status.FAIL);
    }

    @Test
    @DisplayName("open work is counted until the answer arrives")
    void series() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("trial", Workload.Type.SUSTAINED, 3, 3, 1, 3, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        scenario.attempts.add(read(0, 0, 1_500));
        scenario.attempts.add(read(1, 1_000, 100));
        scenario.attempts.add(read(2, 2_000, 5_000));

        Metrics metrics = Verifier.verify(scenario.build(), 0).metrics();

        assertThat(metrics.series()).extracting(Metrics.Second::outstanding).containsExactly(1L, 0L, 1L);
        assertThat(metrics.series()).extracting(Metrics.Second::completed).containsExactly(0L, 2L, 0L);
        assertThat(metrics.total().latency()).isEqualTo(new Latency(3, 100.0, 1_500.0, 5_000.0, 5_000.0, 5_000.0));
    }

    @Test
    @DisplayName("percentiles are values that were really measured")
    void percentiles() {
        double[] values = IntStream.rangeClosed(1, 100).mapToDouble(i -> i).toArray();

        assertThat(Latency.of(values)).isEqualTo(new Latency(100, 1.0, 50.0, 95.0, 99.0, 100.0));
        assertThat(Latency.of(new double[0]).p50()).isNull();
    }

    private static Check check(Scenario scenario, String id) {
        return Verifier.verify(scenario.build(), 0).checks().stream()
                .filter(check -> check.id().equals(id)).findFirst().orElseThrow();
    }
}

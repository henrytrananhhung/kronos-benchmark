package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.Latency;
import com.kronos.benchmark.worker.result.Metrics;
import java.util.List;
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
    @CsvSource({"0, PASS", "5, PASS", "20, REPORTED"})
    @DisplayName("a constant delay passes, growing open work is reported against the proposed rule")
    void pace(int slowerPerSecond, CheckStatus expected) {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 10, 180, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        IntStream.range(0, 1_800).forEach(i ->
                scenario.attempts.add(read(i, i * 100L, 10_000 + (long) slowerPerSecond * i / 10)));

        Check pace = check(scenario, "performance.keeps-pace");

        assertThat(pace.status()).as(pace.actual()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} operations missing in the first 10 seconds, k6 dropped {1}, summary {2}: {3}")
    @CsvSource({
        "0, 0, true, PASS, ''",
        "1, 1, true, REPORTED, within",
        "18, 18, true, REPORTED, within",
        "19, 19, true, REPORTED, above",
        "19, 5, true, INVALID, above",
        "1, 0, false, INVALID, within"})
    @DisplayName("a shortfall that k6 dropped is reported and keeps the verdict; one without evidence needs a review")
    void delivery(int missing, long dropped, boolean k6Finished, CheckStatus expected, String reference) {
        Scenario scenario = new Scenario();
        // 10 per second for 180 seconds: 1,800 planned, 1% of them is 18.
        scenario.workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 10, 180, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        scenario.dropped = dropped;
        scenario.k6Finished = k6Finished;
        IntStream.range(missing, 1_800).forEach(i -> scenario.attempts.add(read(i, i * 100L, 10)));

        Check delivered = check(scenario, "performance.load-delivered");

        assertThat(delivered.status()).as(delivered.actual()).isEqualTo(expected);
        assertThat(Verifier.verdict(List.of(delivered)))
                .isEqualTo(expected == CheckStatus.INVALID ? Verdict.INVALID : Verdict.PASS);
        if (missing == 0) {
            return;
        }
        assertThat(delivered.actual())
                .contains("Workload delivery: ")
                .contains(missing + " planned operations not sent")
                .contains(reference + " the proposed reference of 1%, which is not approved")
                .doesNotContain("100%");
        if (expected == CheckStatus.REPORTED) {
            assertThat(delivered.actual()).contains("k6 dropped these iterations, because no virtual user was free")
                    .contains("these numbers do not show which").contains("it does not change the verdict");
        } else {
            assertThat(delivered.actual()).contains("needs a review")
                    .contains("does not count as a failure of the application")
                    .contains(k6Finished ? (missing - dropped) + " have no record and no known cause"
                            : "k6 left no summary");
        }
        // A single operation may belong to the next block, so only a larger gap names its block.
        if (missing > 1) {
            assertThat(delivered.offenders()).containsExactly(
                    "seconds 0 to 10: " + (100 - missing) + " of 100 sent");
        } else {
            assertThat(delivered.offenders()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} of 270,000 missing: {1}% delivered, {2}% not sent")
    @CsvSource({
        "1, 99.9996, 0.0004, within",
        "1058, 99.608, 0.392, within",
        "13499, 95.0004, 4.9996, above",
        "13500, 95, 5, above",
        "13501, 94.9996, 5.0004, above"})
    @DisplayName("a share is never shown as 100%, 0% or another whole percent that it is not")
    void deliveryShare(int missing, String delivery, String shortfall, String reference) {
        Scenario scenario = new Scenario();
        // 1,500 per second for 180 seconds: 270,000 planned.
        scenario.workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 1_500, 180, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        scenario.dropped = missing;
        IntStream.range(missing, 270_000).forEach(i -> scenario.attempts.add(read(i, i * 2L / 3, 10)));

        Check delivered = check(scenario, "performance.load-delivered");

        assertThat(delivered.status()).as(delivered.actual()).isEqualTo(CheckStatus.REPORTED);
        assertThat(delivered.actual()).contains((270_000 - missing) + " of 270000 sent")
                .contains("Workload delivery: " + delivery + "% delivered, " + missing
                        + " planned operations not sent (" + shortfall + "%, " + reference + " the proposed");
        assertThat(Verifier.verdict(List.of(delivered))).isEqualTo(Verdict.PASS);
    }

    @Test
    @DisplayName("a race is judged by its stored reservations; errors are reported, not judged")
    void raceTotal() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("race", WorkloadType.RACE, 4, 2, null, null, 0, null, 4, 4, null);
        scenario.attempts.clear();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s2", Outcome.SUCCESS, null, "r2");
        scenario.reserve(2, "u3", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        scenario.reserve(3, "u4", "s2", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(CheckStatus.PASS);
        assertThat(check(scenario, "performance.load-delivered").status()).isEqualTo(CheckStatus.PASS);

        assertThat(check(scenario, "performance.served").status()).isEqualTo(CheckStatus.PASS);

        // Every space is stored correctly, one user got an error: passed, with the error reported.
        scenario.reserve(3, "u4", "s2", Outcome.CAPACITY_ERROR, null, null);
        scenario.account("u3", 0, 0, 0);
        scenario.account("u4", 0, 0, 0);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(CheckStatus.PASS);
        Check served = check(scenario, "performance.served");
        assertThat(served.status()).isEqualTo(CheckStatus.REPORTED);
        assertThat(served.actual()).startsWith("3 of 4 users got a space or a business refusal")
                .contains("1 CAPACITY_ERROR").contains("Expected: 2 successes and 2 business refusals");
        List<Check> checks = Verifier.verify(scenario.build(), 0).checks();
        assertThat(Verifier.verdict(checks)).as(checks.stream().filter(check -> check.status() == CheckStatus.FAIL)
                .map(Check::id).toList().toString()).isEqualTo(Verdict.PASS);

        scenario.attempts.removeLast();
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(check(scenario, "performance.load-delivered").status()).isEqualTo(CheckStatus.INVALID);
    }

    @Test
    @DisplayName("a space that stayed free fails the race when the application answered for it, else it is left open")
    void raceWithFreeSpace() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("race", WorkloadType.RACE, 4, 2, null, null, 0, null, 4, 4, null);
        scenario.attempts.clear();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s2", Outcome.TECHNICAL_ERROR, null, null);
        scenario.reserve(2, "u3", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        scenario.reserve(3, "u4", "s2", Outcome.UNKNOWN, null, null);
        scenario.reservations.removeIf(reservation -> reservation.spaceId().equals("s2"));
        Check answered = check(scenario, "reservation.race-total");
        assertThat(answered.status()).isEqualTo(CheckStatus.FAIL);
        assertThat(answered.offenders()).containsExactly(
                "space s2 stayed free, although the application answered 1 of 2 requests for it");

        // Neither request for space 2 got any answer: Kronos cannot tell whether they reached the application.
        scenario.reserve(1, "u2", "s2", Outcome.UNKNOWN, null, null);
        Check silent = check(scenario, "reservation.race-total");
        assertThat(silent.status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(silent.actual()).contains("separate review");
    }

    @Test
    @DisplayName("a space given to two users fails the race, also among errors")
    void raceDoubleBookingWithErrors() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("race", WorkloadType.RACE, 4, 2, null, null, 0, null, 4, 4, null);
        scenario.attempts.clear();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s2", Outcome.SUCCESS, null, "r2");
        scenario.reserve(2, "u3", "s1", Outcome.TECHNICAL_ERROR, null, null);
        scenario.reserve(3, "u4", "s2", Outcome.CAPACITY_ERROR, null, null);
        scenario.store("r3", "u3", "s1");

        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(CheckStatus.FAIL);
        assertThat(check(scenario, "reservation.unique-space").status()).isEqualTo(CheckStatus.FAIL);
        assertThat(Verifier.verdict(Verifier.verify(scenario.build(), 0).checks())).isEqualTo(Verdict.FAIL);
    }

    /** 10 operations per second for 180 seconds, half of them accepted for later and finished after the given time. */
    private static Scenario accepting(LongFunction<Long> finishedAfter) {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 10, 180, 0, 1, 1, 1, null);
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
    @DisplayName("errors and accepted operations without an outcome are reported against the proposed tolerance")
    void servedWithoutOutcome() {
        Scenario scenario = accepting(i -> null);
        assertThat(check(scenario, "performance.served").status()).isEqualTo(CheckStatus.REPORTED);

        // 11 errors in one block of 100 are more than the tolerance, whatever the open operations turn out to be.
        for (int i = 0; i < 22; i += 2) {
            Attempt read = scenario.attempts.get(i);
            scenario.attempts.set(i, new Attempt(read.operation(), read.record(), "u1", null, null,
                    Outcome.TECHNICAL_ERROR, null, read.finalMillis(), true));
        }
        Check served = check(scenario, "performance.served");
        assertThat(served.status()).isEqualTo(CheckStatus.REPORTED);
        assertThat(served.actual()).contains("the proposed 1%").contains("does not change the verdict");
    }

    @Test
    @DisplayName("growth of open work is reported, never judged, and passes only as far as completion times prove it")
    void paceWithUnknownTimes() {
        assertThat(check(accepting(i -> 2_000L), "performance.keeps-pace").status()).isEqualTo(CheckStatus.PASS);
        assertThat(check(accepting(i -> null), "performance.keeps-pace").status()).isEqualTo(CheckStatus.REPORTED);
        // Work that takes longer and longer is proven by the known times, although 1 of 100 is unknown.
        Scenario growing = accepting(i -> i % 100 == 1 ? null : 60 * i);
        assertThat(check(growing, "performance.keeps-pace").status()).isEqualTo(CheckStatus.REPORTED);
        // The few unknown ones could not break the rule even if they never ended.
        assertThat(check(accepting(i -> i % 400 == 1 ? null : 2_000L), "performance.keeps-pace").status())
                .isEqualTo(CheckStatus.PASS);
    }

    @Test
    @DisplayName("open work that shrinks is said in words, without a number below zero and with the same status")
    void shrinkingPace() {
        // The work of minute 2 takes long, so minute 3 has less of it open.
        LongFunction<Long> slowInMinute2 = i -> i >= 600 && i < 1_200 ? 20_000L : 2_000L;
        Check shrinking = check(accepting(slowInMinute2), "performance.keeps-pace");
        assertThat(shrinking.status()).isEqualTo(CheckStatus.PASS);
        assertThat(shrinking.actual())
                .matches("Open operations shrink by \\d\\.\\d per second, a growth of at most 0\\.1 is allowed");

        Check unknown = check(accepting(i -> i >= 1_200 ? null : slowInMinute2.apply(i)), "performance.keeps-pace");
        assertThat(unknown.status()).isEqualTo(CheckStatus.REPORTED);
        assertThat(unknown.actual())
                .containsPattern("change by between \\d\\.\\d fewer and \\d\\.\\d more per second")
                .doesNotContainPattern("-\\d");
    }

    @Test
    @DisplayName("a race with an open request is undecided, unless the stored reservations already break the rule")
    void raceWithOpenRequest() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("race", WorkloadType.RACE, 4, 2, null, null, 0, null, 4, 4, null);
        scenario.attempts.clear();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s2", Outcome.SUCCESS, null, "r2");
        scenario.reserve(2, "u3", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        scenario.acceptReservation(3, "u4", "s2", Outcome.PENDING, null, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(CheckStatus.INCOMPLETE);

        scenario.reserve(2, "u3", "s1", Outcome.CAPACITY_ERROR, null, null);
        assertThat(check(scenario, "reservation.race-total").status()).isEqualTo(CheckStatus.INCOMPLETE);

        scenario.reserve(2, "u3", "s1", Outcome.SUCCESS, null, "r3");
        scenario.store("r3", "u3", "s1");
        assertThat(check(scenario, "reservation.race-total").status()).as("3 winners for 2 spaces")
                .isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("open work is counted until the answer arrives")
    void series() {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 1, 3, 0, 1, 1, 1, null);
        scenario.attempts.clear();
        scenario.attempts.add(read(0, 0, 1_500));
        scenario.attempts.add(read(1, 1_000, 100));
        scenario.attempts.add(read(2, 2_000, 5_000));

        Metrics metrics = Verifier.verify(scenario.build(), 0).metrics();

        assertThat(metrics.series()).extracting(Metrics.Second::outstanding).containsExactly(1L, 0L, 1L);
        assertThat(metrics.series()).extracting(Metrics.Second::completed).containsExactly(0L, 2L, 0L);
        assertThat(metrics.total().latency()).isEqualTo(new Latency(3, 100.0, 1_500.0, 5_000.0, 5_000.0, 5_000.0, 2_200.0));
    }

    @Test
    @DisplayName("percentiles are values that were really measured")
    void percentiles() {
        double[] values = IntStream.rangeClosed(1, 100).mapToDouble(i -> i).toArray();

        assertThat(Latency.of(values)).isEqualTo(new Latency(100, 1.0, 50.0, 95.0, 99.0, 100.0, 50.5));
        assertThat(Latency.of(new double[0]).p50()).isNull();
    }

    private static Check check(Scenario scenario, String id) {
        return Verifier.verify(scenario.build(), 0).checks().stream()
                .filter(check -> check.id().equals(id)).findFirst().orElseThrow();
    }
}

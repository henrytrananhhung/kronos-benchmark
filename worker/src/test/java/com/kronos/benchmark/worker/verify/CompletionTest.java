package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.worker.result.Completion;
import com.kronos.benchmark.worker.result.Latency;
import com.kronos.benchmark.worker.result.Metrics;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Time until work was finished, beside the time until the application answered. */
class CompletionTest {

    private final Scenario run = new Scenario();

    /** Four accepted requests: two finished, one without a usable time and one without an outcome. */
    private void acceptFour() {
        run.acceptReservation(0, "u1", "s1", Outcome.SUCCESS, null, 2_000L);
        run.acceptReservation(1, "u2", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, 60_000L);
        run.acceptReservation(2, "u1", "s2", Outcome.SUCCESS, null, null);
        run.acceptReservation(3, "u2", "s2", Outcome.PENDING, null, null);
    }

    private static Map<Outcome, Long> outcomes(Map<Outcome, Long> found) {
        return Arrays.stream(Outcome.values())
                .collect(Collectors.toMap(outcome -> outcome, outcome -> found.getOrDefault(outcome, 0L)));
    }

    private Metrics metrics() {
        return Verifier.verify(run.build(), 0).metrics();
    }

    @Test
    @DisplayName("nothing is added when every answer was final")
    void synchronous() {
        assertThat(metrics().completion()).isNull();
        assertThat(JsonMappers.standard().valueToTree(metrics()).has("completion")).isFalse();
    }

    @Test
    @DisplayName("finished, unfinished and untimed operations are counted apart, and no time is invented")
    void counts() {
        acceptFour();

        Completion.Part total = metrics().completion().total();

        assertThat(total).isEqualTo(new Completion.Part(
                4, 3, 1, 1, new Latency(2, 2_000.0, 2_000.0, 60_000.0, 60_000.0, 60_000.0, 31_000.0),
                outcomes(Map.of(Outcome.SUCCESS, 2L, Outcome.REJECTED, 1L, Outcome.PENDING, 1L)),
                Map.of("SPACE_TAKEN", 1L)));
        assertThat(metrics().completion().byOperation()).containsOnlyKeys("reserve").containsValue(total);
    }

    @Test
    @DisplayName("the latency of the answers stays what k6 measured")
    void answerLatency() {
        Latency before = metrics().total().latency();
        acceptFour();

        assertThat(metrics().total().latency()).isEqualTo(before).extracting(Latency::max).isEqualTo(5.0);
    }

    @Test
    @DisplayName("open at the end of the load is everything that is not proven to be finished by then")
    void openAtLoadEnd() {
        acceptFour();

        assertThat(metrics().completion().openAtLoadEnd()).isEqualTo(3);
    }

    @Test
    @DisplayName("without an audit, nothing is finished, settled or measured")
    void noAudit() {
        run.auditReadable = false;
        run.acceptReservation(0, "u1", "s1", Outcome.PENDING, null, null);

        Completion completion = metrics().completion();

        assertThat(completion.total()).isEqualTo(
                new Completion.Part(1, 0, 1, 0, new Latency(0, null, null, null, null, null, null),
                        outcomes(Map.of(Outcome.PENDING, 1L)), Map.of()));
        assertThat(completion.settled()).isFalse();
        assertThat(completion.settlementMillis()).isNull();
        assertThat(completion.clockUncertaintyMillis()).isNull();
    }

    @Test
    @DisplayName("the settlement is reported only when the application finished")
    void settlement() {
        acceptFour();
        run.settlement = Duration.ofMillis(4_200);
        assertThat(metrics().completion().settled()).isTrue();
        assertThat(metrics().completion().settlementMillis()).isEqualTo(4_200);

        run.settlement = null;
        assertThat(metrics().completion().settled()).isFalse();
        assertThat(metrics().completion().settlementMillis()).isNull();
    }

    /** One accepted reservation per second for 180 seconds. */
    private void acceptForThreeMinutes(long finishedAfter) {
        run.workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 1, 180, 0, 1, 1, 1, null);
        run.attempts.clear();
        IntStream.range(0, 180).forEach(i -> run.acceptReservation(
                i, "u1", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, finishedAfter * (i + 1)));
    }

    @Test
    @DisplayName("the growth of open work needs three minutes and every completion time")
    void growth() {
        acceptFour();
        assertThat(metrics().completion().backlogGrowthPerSecond()).as("a short load").isNull();

        acceptForThreeMinutes(0);
        assertThat(metrics().completion().backlogGrowthPerSecond()).isZero();

        acceptForThreeMinutes(1_000);
        assertThat(metrics().completion().backlogGrowthPerSecond()).isPositive();

        run.acceptReservation(7, "u1", "s1", Outcome.PENDING, null, null);
        assertThat(metrics().completion().backlogGrowthPerSecond()).as("one unknown time").isNull();
    }

    @Test
    @DisplayName("an earlier result without the later outcomes is read and written as it was")
    void earlierResult() {
        String earlier = "{\"accepted\":1,\"completed\":1,\"outstanding\":0,\"withoutTime\":0,\"latency\":"
                + "{\"samples\":0,\"min\":null,\"p50\":null,\"p95\":null,\"p99\":null,\"max\":null}}";

        Completion.Part part = JsonMappers.standard().readValue(earlier, Completion.Part.class);

        assertThat(part.outcomes()).isNull();
        assertThat(JsonMappers.standard().writeValueAsString(part)).isEqualTo(earlier);
    }
}

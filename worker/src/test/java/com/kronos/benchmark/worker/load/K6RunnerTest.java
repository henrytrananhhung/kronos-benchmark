package com.kronos.benchmark.worker.load;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.Workload;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class K6RunnerTest {

    /** 3 s of warm-up with 10 operations per second. */
    private static final Workload TRIAL = Workload.trial(50, 20, 15, 20, 40);

    private static OperationRecord sent(int index, long millis) {
        return new OperationRecord(index, millis, millis + 5, 200, Outcome.SUCCESS, null, 5, null, 0);
    }

    @Test
    @DisplayName("the measured part begins with the real arrival clock, and one late operation does not move it")
    void arrivalStart() {
        // The clock started at 50,000. Operation 0 was 60 ms late. Index 29 is the first measured one.
        Long start = K6Runner.arrivalStart(TRIAL,
                List.of(sent(0, 50_160), sent(1, 50_200), sent(28, 52_901), sent(29, 53_000)));

        assertThat(TRIAL.warmUpOperations()).isEqualTo(29);
        assertThat(start).isEqualTo(52_999);
    }

    @Test
    @DisplayName("dropped arrivals in the warm-up do not make the measured part begin too early")
    void droppedWarmUp() {
        // Arrivals 2 and 3 were dropped, so index 1 was sent at the time of the fourth arrival.
        assertThat(K6Runner.arrivalStart(TRIAL, List.of(sent(0, 50_100), sent(1, 50_400)))).isEqualTo(52_999);
        assertThat(K6Runner.arrivalStart(TRIAL, List.of())).isNull();
    }

    private static final Instant STARTED = Instant.ofEpochMilli(40_000);
    private static final Instant ENDED = Instant.ofEpochMilli(90_000);

    @Test
    @DisplayName("a constant load is measured for its planned time, even when late answers come after it")
    void sustainedTiming() {
        LoadTiming timing = K6Runner.timing(TRIAL, STARTED, 52_999L, List.of(sent(29, 53_000), sent(300, 69_000)), ENDED);

        assertThat(timing).isEqualTo(
                new LoadTiming(STARTED, Instant.ofEpochMilli(52_999), Instant.ofEpochMilli(67_999), ENDED));
    }

    @Test
    @DisplayName("a race is measured until its last answer")
    void raceTiming() {
        LoadTiming timing = K6Runner.timing(Workload.race(1_000), STARTED, 50_000L,
                List.of(sent(0, 50_010), sent(1, 50_400), sent(2, 50_100)), ENDED);

        assertThat(timing).isEqualTo(
                new LoadTiming(STARTED, Instant.ofEpochMilli(50_000), Instant.ofEpochMilli(50_405), ENDED));
    }

    @Test
    @DisplayName("without a measured request there is no measured part")
    void noMeasuredPart() {
        assertThat(K6Runner.timing(TRIAL, STARTED, null, List.of(), ENDED))
                .isEqualTo(new LoadTiming(STARTED, null, null, ENDED));
    }
}

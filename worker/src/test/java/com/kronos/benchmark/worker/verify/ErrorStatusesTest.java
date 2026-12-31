package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.result.Metrics;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The HTTP status of requests that ended as an error, counted from the records of k6. */
class ErrorStatusesTest {

    private final Scenario run = new Scenario();

    /** The request at this place was answered with this status, and no rule or a rule for overload fitted. */
    private void fail(int index, int status, Outcome outcome) {
        run.reserve(index, "u3", "s3", outcome, null, null);
        Attempt attempt = run.attempts.get(index);
        OperationRecord seen = attempt.record();
        run.attempts.set(index, new Attempt(attempt.operation(),
                new OperationRecord(seen.index(), seen.sentMillis(), seen.endedMillis(), status, outcome, null,
                        seen.durationMillis(), null, 0),
                attempt.userId(), attempt.spaceId(), null, outcome, null, attempt.finalMillis(), true));
    }

    private Metrics metrics() {
        return Verifier.verify(run.build(), 0).metrics();
    }

    @Test
    @DisplayName("a run without errors has no such part, so its result looks as before")
    void withoutErrors() {
        assertThat(metrics().total().errorStatuses()).isNull();
        assertThat(JsonMappers.standard().writeValueAsString(metrics())).doesNotContain("errorStatuses");
    }

    @Test
    @DisplayName("every status is counted, for each kind of error and each operation")
    void counted() {
        fail(1, 404, Outcome.TECHNICAL_ERROR);
        fail(2, 404, Outcome.TECHNICAL_ERROR);
        fail(6, 500, Outcome.TECHNICAL_ERROR);
        fail(7, 503, Outcome.CAPACITY_ERROR);

        Map<Outcome, Map<Integer, Long>> expected = Map.of(Outcome.TECHNICAL_ERROR, Map.of(404, 2L, 500, 1L),
                Outcome.CAPACITY_ERROR, Map.of(503, 1L));
        assertThat(metrics().total().errorStatuses()).isEqualTo(expected);
        assertThat(metrics().byOperation().get("reserve").errorStatuses()).isEqualTo(expected);
        assertThat(metrics().byOperation().get("deposit").errorStatuses()).isNull();
    }

    @Test
    @DisplayName("a request without any answer has no status")
    void withoutAnswer() {
        fail(1, 0, Outcome.UNKNOWN);

        assertThat(metrics().total().errorStatuses()).isNull();
    }

    @Test
    @DisplayName("accepted work that failed later is not shown as an error with the status of its acceptance")
    void failedLater() {
        run.acceptReservation(2, "u1", "s2", Outcome.TECHNICAL_ERROR, null, 2_000L);

        assertThat(metrics().total().outcomes()).containsEntry(Outcome.TECHNICAL_ERROR, 1L);
        assertThat(metrics().total().errorStatuses()).isEmpty();
    }
}

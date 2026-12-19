package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.exception.RefusedException;
import com.kronos.benchmark.worker.state.OpenBatch;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Test data that a run leaves for investigation stands in the way of the next run at the same target, and only there. */
class BatchesInTheWayTest {

    private static final String ADDRESS = "http://parking:8080";

    private static OpenBatch batch(String id, String application, String address, boolean kept) {
        JsonNode configuration = JsonMappers.standard().readTree(
                "{\"application\":{\"id\":\"" + application + "\",\"baseUrl\":\"" + address + "\"}}");
        return new OpenBatch(id, "20261219-100000-abcdef", application, Workload.race(1_000), Instant.EPOCH,
                configuration, kept, null, null);
    }

    @Test
    @DisplayName("kept test data of the same application refuses the start without consent, and names what is kept")
    void keptWithoutConsent() {
        List<OpenBatch> open = List.of(batch("b-1", "parking", ADDRESS, true));

        assertThatThrownBy(() -> BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of()))
                .isInstanceOf(RefusedException.class)
                .hasMessageContaining("20261219-100000-abcdef").hasMessageContaining("b-1")
                .hasMessageContaining("parking").hasMessageContaining(ADDRESS);
    }

    @Test
    @DisplayName("kept test data of another application at the same address is in the way too")
    void sameAddress() {
        List<OpenBatch> open = List.of(batch("b-1", "copy-of-parking", ADDRESS, true));

        assertThatThrownBy(() -> BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of()))
                .isInstanceOf(RefusedException.class).hasMessageContaining("copy-of-parking");
    }

    @Test
    @DisplayName("an independent application at another address can run beside kept test data")
    void independent() {
        List<OpenBatch> open = List.of(batch("b-1", "other", "http://other:8080", true));

        assertThat(BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of())).isEmpty();
    }

    @Test
    @DisplayName("with consent, kept test data is removed first, together with leftovers of the same target")
    void consent() {
        List<OpenBatch> open = List.of(batch("b-1", "parking", ADDRESS, true), batch("b-2", "parking", ADDRESS, false));

        assertThat(BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of("b-1")))
                .extracting(OpenBatch::batchId).containsExactly("b-1", "b-2");
    }

    @Test
    @DisplayName("nothing is removed when one kept batch in the way has no consent")
    void partialConsent() {
        List<OpenBatch> open = List.of(batch("b-1", "parking", ADDRESS, true), batch("b-2", "copy", ADDRESS, true));

        assertThatThrownBy(() -> BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of("b-1")))
                .isInstanceOf(RefusedException.class).hasMessageContaining("b-2");
    }

    @Test
    @DisplayName("kept test data at the earlier address of the application is removed there with consent")
    void movedApplication() {
        List<OpenBatch> open = List.of(batch("b-1", "parking", "http://old:8080", true));

        assertThat(BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of("b-1"))).hasSize(1);
    }

    @Test
    @DisplayName("a leftover at the earlier address of the application still needs the recover command")
    void leftoverAtOldAddress() {
        List<OpenBatch> open = List.of(batch("b-1", "parking", "http://old:8080", false));

        assertThatThrownBy(() -> BenchmarkRunner.inTheWay(open, "parking", ADDRESS, List.of()))
                .isInstanceOf(RefusedException.class).hasMessageContaining("recover command");
    }

    @Test
    @DisplayName("a marker of an older worker is a leftover, and a new marker writes nothing it does not need")
    void markerFormat() {
        OpenBatch old = batch("b-1", "parking", ADDRESS, false);
        JsonNode written = JsonMappers.standard().valueToTree(old);

        assertThat(written.has("retained")).isFalse();
        assertThat(written.has("problem")).isFalse();
        assertThat(JsonMappers.standard().treeToValue(written, OpenBatch.class).retained()).isFalse();
        assertThat(JsonMappers.standard().valueToTree(batch("b-1", "parking", ADDRESS, true)).path("retained")
                .asBoolean()).isTrue();
    }
}

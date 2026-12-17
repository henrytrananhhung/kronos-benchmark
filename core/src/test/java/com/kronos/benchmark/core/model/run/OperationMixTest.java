package com.kronos.benchmark.core.model.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OperationMixTest {

    private static final List<OperationMix> MIXES = List.of(OperationMix.STANDARD, OperationMix.RESERVATIONS_ONLY,
            new OperationMix(0, 100, 0), new OperationMix(0, 0, 100), new OperationMix(50, 30, 20),
            new OperationMix(33, 33, 34), new OperationMix(1, 0, 99), new OperationMix(75, 15, 10),
            new OperationMix(50, 50, 0));

    @Test
    @DisplayName("the smallest group keeps the order reserve, spaces, deposit")
    void groups() {
        assertThat(OperationMix.STANDARD.group()).containsExactlyElementsOf(List.of(
                ParkingBenchmark.RESERVE, ParkingBenchmark.RESERVE, ParkingBenchmark.RESERVE, ParkingBenchmark.RESERVE,
                ParkingBenchmark.RESERVE, ParkingBenchmark.RESERVE, ParkingBenchmark.RESERVE,
                ParkingBenchmark.READ_SPACES, ParkingBenchmark.READ_SPACES, ParkingBenchmark.DEPOSIT));
        assertThat(OperationMix.RESERVATIONS_ONLY.group()).containsExactly(ParkingBenchmark.RESERVE);
        assertThat(new OperationMix(33, 33, 34).group()).hasSize(100);
        assertThat(new OperationMix(75, 15, 10).group()).hasSize(20);
    }

    @Test
    @DisplayName("counts always add up to the scheduled operations, and stay within one of the exact share")
    void counts() {
        for (OperationMix mix : MIXES) {
            for (int total = 0; total <= 1_000; total++) {
                OperationCounts counts = mix.counts(total);
                assertThat(counts.total()).as("%s of %d", mix, total).isEqualTo(total);
                for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
                    double exact = total * mix.percentOf(type) / 100.0;
                    assertThat((double) counts.of(type)).as("%s of %d: %s", mix, total, type)
                            .isBetween(Math.floor(exact), Math.ceil(exact));
                }
            }
        }
    }

    @Test
    @DisplayName("a remainder goes to the largest fraction first, ties to the earlier operation, never to 0%")
    void remainders() {
        assertThat(new OperationMix(33, 33, 34).counts(50)).isEqualTo(new OperationCounts(17, 16, 17));
        assertThat(OperationMix.STANDARD.counts(1_001)).isEqualTo(new OperationCounts(701, 200, 100));
        // 9 left over: 6.3, 1.8 and 0.9 give 6, 1 and 0, and the two largest fractions get one more.
        assertThat(OperationMix.STANDARD.counts(1_009)).isEqualTo(new OperationCounts(706, 202, 101));
        assertThat(new OperationMix(50, 50, 0).counts(3)).isEqualTo(new OperationCounts(2, 1, 0));
        assertThat(new OperationMix(0, 100, 0).counts(7)).isEqualTo(new OperationCounts(0, 7, 0));
        assertThat(new OperationMix(1, 0, 99).counts(91)).isEqualTo(new OperationCounts(1, 0, 90));
        for (OperationMix mix : MIXES) {
            for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
                if (!mix.includes(type)) {
                    assertThat(Collections.max(List.of(mix.counts(997).of(type), mix.counts(1).of(type)))).isZero();
                }
            }
        }
    }

    @Test
    @DisplayName("refuses shares outside 0 to 100, and totals other than 100")
    void refusals() {
        for (OperationMix wrong : List.of(new OperationMix(70, 20, 9), new OperationMix(101, 0, -1),
                new OperationMix(0, 0, 0), new OperationMix(70, 20, 20))) {
            assertThatThrownBy(wrong::check).isInstanceOf(InvalidOptionsException.class);
        }
    }
}

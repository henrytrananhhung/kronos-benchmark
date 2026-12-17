package com.kronos.benchmark.core.model.operation;

import java.util.List;

/**
 * The operations of a benchmark.
 *
 * @param all    in the order of plans, files and pages. The order decides which plan a random seed gives
 * @param race   what every user sends once in a race. It competes for the spaces, so it needs {@code Input.SPACE}
 * @param warmUp what opens the connections before the measurement. It only reads
 */
public record BenchmarkOperations(List<BenchmarkOperation> all, BenchmarkOperation race, BenchmarkOperation warmUp) {

    public BenchmarkOperations {
        all = List.copyOf(all);
    }
}

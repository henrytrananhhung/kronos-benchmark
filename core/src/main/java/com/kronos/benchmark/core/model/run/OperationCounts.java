package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A number for each business operation, for example the planned operations of an execution.
 *
 * @param counts by the name of the operation, in the order of the benchmark
 */
public record OperationCounts(@JsonValue Map<String, Integer> counts) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public OperationCounts {
        counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }

    /** All executions of a run together. */
    public static OperationCounts sum(List<OperationCounts> parts) {
        Map<String, Integer> sum = new LinkedHashMap<>();
        parts.forEach(part -> part.counts().forEach((name, count) -> sum.merge(name, count, Integer::sum)));
        return new OperationCounts(sum);
    }

    /** Zero for an operation that the workload does not know. */
    public int of(BenchmarkOperation operation) {
        return counts.getOrDefault(operation.id(), 0);
    }

    public int total() {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }
}

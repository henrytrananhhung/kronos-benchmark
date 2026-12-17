package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;

/** A number for each business operation, for example the planned operations of an execution. */
public record OperationCounts(int reserve, int spaces, int deposit) {

    public int of(BenchmarkOperation type) {
        return switch (type.id()) {
            case "reserve" -> reserve;
            case "spaces" -> spaces;
            case "deposit" -> deposit;
            default -> 0;
        };
    }

    @JsonIgnore
    public int total() {
        return reserve + spaces + deposit;
    }
}

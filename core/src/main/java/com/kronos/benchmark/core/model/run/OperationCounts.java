package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.kronos.benchmark.core.model.operation.OperationType;

/** A number for each business operation, for example the planned operations of an execution. */
public record OperationCounts(int reserve, int spaces, int deposit) {

    public int of(OperationType type) {
        return switch (type) {
            case RESERVE -> reserve;
            case SPACES -> spaces;
            case DEPOSIT -> deposit;
        };
    }

    @JsonIgnore
    public int total() {
        return reserve + spaces + deposit;
    }
}

package com.kronos.benchmark.core.model.configuration;

import com.kronos.benchmark.core.model.operation.OperationType;

public record Operations(Operation reserve, Operation deposit, Operation spaces) {

    public Operation get(OperationType type) {
        return switch (type) {
            case RESERVE -> reserve;
            case DEPOSIT -> deposit;
            case SPACES -> spaces;
        };
    }
}

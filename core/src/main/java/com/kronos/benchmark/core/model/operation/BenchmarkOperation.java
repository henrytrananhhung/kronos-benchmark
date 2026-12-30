package com.kronos.benchmark.core.model.operation;

import java.util.Set;

/**
 * One kind of business operation that the test users of a benchmark send. A benchmark may define any number of them;
 * Kronos administrators do this in code, never a participant.
 *
 * @param id     name in configurations, plans and results
 * @param plural many of them, in messages
 * @param inputs what Kronos chooses for each request, besides the user and the ID of the operation
 */
public record BenchmarkOperation(String id, String plural, Set<OperationInput> inputs) {

    public BenchmarkOperation {
        inputs = Set.copyOf(inputs);
    }

    public boolean uses(OperationInput input) {
        return inputs.contains(input);
    }

    @Override
    public String toString() {
        return id;
    }
}

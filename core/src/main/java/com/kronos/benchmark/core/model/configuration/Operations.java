package com.kronos.benchmark.core.model.configuration;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How the application offers each operation of the benchmark.
 *
 * @param byId the schema of the configuration says which names are required
 */
public record Operations(@JsonValue Map<String, Operation> byId) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public Operations {
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    }

    /** Null only in an unfinished configuration. */
    public Operation get(BenchmarkOperation operation) {
        return byId.get(operation.id());
    }
}

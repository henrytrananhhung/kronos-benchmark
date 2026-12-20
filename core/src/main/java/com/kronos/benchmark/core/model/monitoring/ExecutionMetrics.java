package com.kronos.benchmark.core.model.monitoring;

import java.util.List;

public record ExecutionMetrics(String executionId, List<Metric> metrics) {

    public ExecutionMetrics {
        metrics = List.copyOf(metrics);
    }
}

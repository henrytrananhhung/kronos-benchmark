package com.kronos.benchmark.worker.result;

import com.kronos.benchmark.core.model.operation.Outcome;
import java.util.List;
import java.util.Map;

/** Numbers of the measured part. Every value comes from single records, never from averaged values. */
public record Metrics(
        long scheduled,
        long submitted,
        long dropped,
        long httpRequests,
        Double launchSpreadMillis,
        OperationMetrics total,
        Map<String, OperationMetrics> byOperation,
        List<Second> series) {

    public record OperationMetrics(
            long submitted, Map<Outcome, Long> outcomes, Map<String, Long> rejectionReasons, Latency latency) {
    }

    /** One second of the measured part. */
    public record Second(
            int second,
            long scheduled,
            long submitted,
            long completed,
            long outstanding,
            long errors,
            Double p50,
            Double p95,
            Double p99) {
    }
}

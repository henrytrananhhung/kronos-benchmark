package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.operation.Outcome;
import java.util.List;
import java.util.Map;

/**
 * Numbers of the measured part. Every value comes from single records, never from averaged values.
 *
 * @param completion only when the application accepted requests for later. Missing in all other results
 */
public record Metrics(
        long scheduled,
        long submitted,
        long dropped,
        long httpRequests,
        Double launchSpreadMillis,
        OperationMetrics total,
        Map<String, OperationMetrics> byOperation,
        List<Second> series,
        @JsonInclude(JsonInclude.Include.NON_NULL) Completion completion) {

    /**
     * @param errorStatuses how often each HTTP status was the direct answer of a request that ended as an error. Empty when
     *                      every error came later, from the audit of accepted work. Null, and so missing, without an error
     *                      and in results that were written before the status was counted
     */
    public record OperationMetrics(
            long submitted,
            Map<Outcome, Long> outcomes,
            Map<String, Long> rejectionReasons,
            Latency latency,
            @JsonInclude(JsonInclude.Include.NON_NULL) Map<Outcome, Map<Integer, Long>> errorStatuses) {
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

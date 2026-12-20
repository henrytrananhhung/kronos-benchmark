package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.worker.load.TransportError;
import java.util.Map;

/**
 * What the load generator needed, as evidence about Kronos itself. It never changes a verdict. Null values could not be
 * measured. Everything after the processors is missing in results written before Phase 7, Checkpoint C.
 *
 * @param averageCpuPercent of k6 in the measured part. The peaks cover the whole load, warm-up included
 * @param peakVUs           the largest number of virtual users that k6 had
 * @param transportErrors   requests without a usable answer, by kind, warm-up included. Only the kinds that occurred
 */
public record GeneratorUsage(
        int k6ExitCode, Double peakCpuPercent, Double peakMemoryMegabytes, int availableProcessors,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double averageCpuPercent,
        @JsonInclude(JsonInclude.Include.NON_NULL) Machine machine,
        @JsonInclude(JsonInclude.Include.NON_NULL) Network network,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer peakVUs,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<TransportError, Long> transportErrors) {

    /** The whole computer, whoever used it. Averages cover the measured part. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Machine(
            Double averageCpuPercent, Double peakCpuPercent, Double averageMemoryPercent, Double peakMemoryPercent) {
    }

    /** The network of the worker's container during the whole load. */
    public record Network(
            long receivedBytes, long sentBytes, long sentSegments, long retransmittedSegments, long failedConnections,
            long peakConnections) {
    }
}

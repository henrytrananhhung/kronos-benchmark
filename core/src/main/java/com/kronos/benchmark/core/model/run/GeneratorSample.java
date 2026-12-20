package com.kronos.benchmark.core.model.run;

/**
 * One second of the load generator. The last entry is shorter: it ends when k6 has ended. Null values could not be read,
 * such as the memory of k6 after its end.
 *
 * @param at                    end of the second, in milliseconds since 1970
 * @param machineCpuPercent     share of all processors of the computer, whoever uses them
 * @param k6CpuPercent          share of the processors that this container may use
 * @param receivedBytes         in this second, by this container
 * @param retransmittedSegments TCP segments that had to be sent again in this second
 * @param failedConnections     TCP connections that could not be opened in this second
 * @param connections           open TCP connections at the end of the second
 */
public record GeneratorSample(
        long at,
        Double machineCpuPercent,
        Double machineMemoryPercent,
        Double k6CpuPercent,
        Double k6MemoryMegabytes,
        Long receivedBytes,
        Long sentBytes,
        Long retransmittedSegments,
        Long failedConnections,
        Long connections) {
}

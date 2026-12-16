package com.kronos.benchmark.worker.load;

/** k6's own totals, including the warm-up. */
public record K6Summary(long iterations, long droppedIterations, long httpRequests, int peakVUs) {
}

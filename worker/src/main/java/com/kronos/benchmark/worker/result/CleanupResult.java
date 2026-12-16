package com.kronos.benchmark.worker.result;

/** Whether the test data is gone, and how we know. */
public record CleanupResult(boolean confirmed, String detail) {
}

package com.kronos.benchmark.worker.result;

/** Cost of preparing all requests before the load. */
public record Preparation(int operations, long planBytes, long durationMillis) {
}

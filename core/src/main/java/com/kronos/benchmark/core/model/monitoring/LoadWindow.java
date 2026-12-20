package com.kronos.benchmark.core.model.monitoring;

import com.kronos.benchmark.core.model.run.LoadTiming;

/** When the load of one execution ran. The only thing that the monitor learns about a run. */
public record LoadWindow(String executionId, LoadTiming timing) {
}

package com.kronos.benchmark.worker.result;

/** What k6 needed on this machine. Null values could not be measured. */
public record GeneratorUsage(
        int k6ExitCode, Double peakCpuPercent, Double peakMemoryMegabytes, int availableProcessors) {
}

package com.kronos.benchmark.core.model.run;

/**
 * Names the benchmark project whose requirements and rules a run was planned and judged with.
 *
 * @param version changes with the operations, the official numbers or the correctness rules, not with a release of
 *                Kronos. Results of different versions are not comparable
 */
public record BenchmarkDefinition(String id, String version) {
}

package com.kronos.benchmark.core.model.seed;

import java.time.Instant;

/** What Kronos asks for in one seed call, before it is written in the participant's format. */
public record SeedPageRequest(
        String runId,
        String batchId,
        int offset,
        int count,
        int totalUsers,
        long initialBalanceMinor,
        int requiredSpaces,
        Instant credentialsValidUntil) {
}

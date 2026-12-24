package com.kronos.benchmark.mock.parking.model;

import java.time.Instant;

/** What both seed formats ask for. */
public record SeedOrder(String batchId, int offset, int count, int totalUsers, long openingMinor, String currency,
        int requiredSpaces, Instant credentialsValidUntil) {
}

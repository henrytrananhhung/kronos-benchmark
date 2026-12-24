package com.kronos.benchmark.mock.parking.model;

/** What the audit reports about the money of one user. */
public record AccountFacts(Account account, int depositCount, long depositMinor, long chargedMinor,
        long closingMinor) {
}

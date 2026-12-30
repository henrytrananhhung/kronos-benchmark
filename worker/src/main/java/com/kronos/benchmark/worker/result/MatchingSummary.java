package com.kronos.benchmark.worker.result;

/** Both kinds of operations that change money. */
public record MatchingSummary(Matching reservations, Matching deposits) {
}

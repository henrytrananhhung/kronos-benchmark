package com.kronos.benchmark.worker.model;

import java.math.BigDecimal;

/** Limits that the mentor has not approved yet. */
public record Limits(int requestTimeoutMillis, int settlementTimeoutSeconds, BigDecimal lossTolerancePercent) {

    public static final Limits PROPOSED = new Limits(30_000, 120, BigDecimal.ONE);

    /** How many of the operations may be lost without breaking the tolerance. */
    public long allowedLoss(long operations) {
        return lossTolerancePercent.multiply(BigDecimal.valueOf(operations)).longValue() / 100;
    }
}

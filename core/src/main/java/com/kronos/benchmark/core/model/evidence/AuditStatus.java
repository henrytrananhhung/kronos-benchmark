package com.kronos.benchmark.core.model.evidence;

import java.time.Instant;
import java.time.LocalDate;

/** Summary of what the application stores for a batch. */
public record AuditStatus(
        String batchId,
        boolean settled,
        long outstanding,
        Instant snapshotAt,
        Instant serverTime,
        String source,
        LocalDate targetDate,
        Long priceMinor,
        String currency,
        AuditTotals totals,
        long otherReservationsOnTargetDate,
        Evidence evidence) {

    public record Evidence(ChargeEvidence charges, BalanceEvidence balances) {
    }
}

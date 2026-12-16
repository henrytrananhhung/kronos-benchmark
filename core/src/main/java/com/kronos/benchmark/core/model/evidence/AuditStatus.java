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
        Totals totals,
        long otherReservationsOnTargetDate,
        Evidence evidence) {

    public record Totals(long reservations, long charges, long accounts, long operations) {

        public long of(AuditSection section) {
            return switch (section) {
                case RESERVATIONS -> reservations;
                case CHARGES -> charges;
                case ACCOUNTS -> accounts;
                case OPERATIONS -> operations;
            };
        }

        public boolean allZero() {
            return reservations == 0 && charges == 0 && accounts == 0 && operations == 0;
        }
    }

    public record Evidence(ChargeEvidence charges, BalanceEvidence balances) {
    }

    public enum ChargeEvidence {
        /** One stored record per charge. */
        TRANSACTIONS,
        /** Only a sum per account. */
        AGGREGATE,
        UNAVAILABLE
    }

    public enum BalanceEvidence {
        AVAILABLE,
        UNAVAILABLE
    }
}

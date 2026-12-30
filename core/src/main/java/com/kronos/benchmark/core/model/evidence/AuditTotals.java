package com.kronos.benchmark.core.model.evidence;

/** How many entries the application stores for a batch, per section of the audit. */
public record AuditTotals(long reservations, long charges, long accounts, long operations) {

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

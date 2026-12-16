package com.kronos.benchmark.core.model.evidence;

/** One user. Amounts are null when the application does not report balances. */
public record AuditAccount(
        String userId,
        String vehicleRef,
        Long openingMinor,
        Long depositCount,
        Long depositMinor,
        Long chargedMinor,
        Long closingMinor) {
}

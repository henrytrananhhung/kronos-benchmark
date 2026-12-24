package com.kronos.benchmark.mock.parking.dto;

import java.time.Instant;
import java.time.LocalDate;

public record AuditStatusResponse(
        String batchId,
        AuditRequest.Section section,
        boolean settled,
        int outstanding,
        Instant snapshotAt,
        Instant serverTime,
        String source,
        LocalDate targetDate,
        Long priceMinor,
        String currency,
        Totals totals,
        int otherReservationsOnTargetDate,
        Evidence evidence) {

    public record Totals(int reservations, int charges, int accounts, int operations) {
    }

    public record Evidence(String charges, String balances) {
    }
}

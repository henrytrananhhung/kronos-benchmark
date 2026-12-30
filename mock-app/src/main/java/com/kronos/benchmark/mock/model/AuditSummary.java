package com.kronos.benchmark.mock.model;

/**
 * How much is stored for a batch.
 *
 * @param batch null when the batch is unknown
 */
public record AuditSummary(Batch batch, int outstanding, int reservations, int charges, int accounts,
        int operations, int otherReservations) {
}

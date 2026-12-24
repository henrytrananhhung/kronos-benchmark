package com.kronos.benchmark.mock.parking.model;

import java.time.Instant;

/**
 * An accepted request that is decided later.
 *
 * @param requestId the ID that connects the request with the audit
 * @param spaceId   only for a reservation
 * @param amount    minor units, only for a deposit
 */
public record Job(Type type, String requestId, Account account, Integer spaceId, Long amount, Instant dueAt) {

    public enum Type {
        RESERVE,
        DEPOSIT
    }

    /**
     * The final outcome, as the audit reports it.
     *
     * @param reason        why it was refused, or null
     * @param reservationId the stored reservation, or null
     */
    public record Finished(Job job, boolean success, String reason, String reservationId, Instant completedAt) {
    }
}

package com.kronos.benchmark.core.model.evidence;

import java.time.Instant;

/**
 * Final outcome of an operation that the application finished in the background.
 *
 * @param type RESERVE or DEPOSIT, as the audit contract names them. Not compared with the operation that was sent
 */
public record AuditOperation(
        String correlationId,
        String type,
        String userId,
        String spaceId,
        Long amountMinor,
        FinalOutcome outcome,
        String reason,
        String reservationId,
        Instant completedAt) {

    public enum FinalOutcome {
        SUCCESS,
        REJECTED,
        FAILED
    }
}

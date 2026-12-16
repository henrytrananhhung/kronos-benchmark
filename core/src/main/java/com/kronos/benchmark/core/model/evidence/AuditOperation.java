package com.kronos.benchmark.core.model.evidence;

import com.kronos.benchmark.core.model.operation.OperationType;
import java.time.Instant;

/** Final outcome of an operation that the application finished in the background. */
public record AuditOperation(
        String correlationId,
        OperationType type,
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

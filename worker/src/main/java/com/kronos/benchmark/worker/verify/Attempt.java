package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import lombok.With;

/**
 * One operation that was really started.
 *
 * @param record        what k6 saw, or null when the record is missing
 * @param userId        the participant's user ID
 * @param spaceId       the participant's space ID, or null
 * @param correlationId ID that links it with the audit, or null
 * @param outcome       final outcome. PENDING when the audit does not clearly say how the operation ended
 * @param reason        reason of a rejection, or null
 * @param finalMillis   when the outcome was final on our clock, or null while it is open or the time is not usable
 * @param measured      whether it belongs to the measured part
 */
public record Attempt(
        PlannedOperation operation,
        OperationRecord record,
        String userId,
        String spaceId,
        String correlationId,
        @With Outcome outcome,
        @With RejectionReason reason,
        @With Long finalMillis,
        boolean measured) {

    public boolean succeeded() {
        return outcome == Outcome.SUCCESS;
    }

    /** Whether the application answered that it decides later. The outcome then comes from the audit. */
    public boolean accepted() {
        return record != null && record.outcome() == Outcome.PENDING;
    }

    /** Whether the application may have stored it although nobody confirmed it. */
    public boolean uncertain() {
        return outcome.mayHaveCommitted();
    }

    /** A success or a refusal that the benchmark provokes on purpose. */
    public boolean servedCorrectly() {
        return succeeded() || (outcome == Outcome.REJECTED && reason != null && reason.expected());
    }

    /** Text for lists of offenders. */
    public String describe() {
        return "operation " + operation.index() + " of user " + userId
                + (spaceId == null ? "" : ", space " + spaceId) + ": " + outcome
                + (reason == null ? "" : " " + reason);
    }
}

package com.kronos.benchmark.worker.load;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;

/**
 * What k6 saw of one operation.
 *
 * @param status         HTTP status, 0 without an answer
 * @param durationMillis time from sending to the end of the answer
 * @param correlationId  ID from the answer, or null
 * @param errorCode      k6's error code, 0 without an error
 */
public record OperationRecord(
        int index,
        long sentMillis,
        long endedMillis,
        int status,
        Outcome outcome,
        RejectionReason reason,
        double durationMillis,
        String correlationId,
        int errorCode) {
}

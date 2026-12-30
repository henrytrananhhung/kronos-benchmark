package com.kronos.benchmark.mock.model;

import java.time.Instant;

/**
 * The final outcome, as the audit reports it.
 *
 * @param reason        why it was refused, or null
 * @param reservationId the stored reservation, or null
 */
public record FinishedJob(Job job, boolean success, String reason, String reservationId, Instant completedAt) {
}

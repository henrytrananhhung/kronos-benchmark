package com.kronos.benchmark.mock.model;

import java.time.Instant;

/**
 * An accepted request that is decided later.
 *
 * @param requestId the ID that connects the request with the audit
 * @param spaceId   only for a reservation
 * @param amount    minor units, only for a deposit
 */
public record Job(JobType type, String requestId, Account account, Integer spaceId, Long amount, Instant dueAt) {
}

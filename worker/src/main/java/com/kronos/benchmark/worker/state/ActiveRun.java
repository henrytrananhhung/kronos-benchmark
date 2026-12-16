package com.kronos.benchmark.worker.state;

import java.time.Instant;

/**
 * Content of active-run.json. Information for people and the portal. It is not a lock.
 *
 * @param mustEndBy deadline that the worker applies to itself
 */
public record ActiveRun(String runId, String ownerId, String applicationId, Instant startedAt, Instant mustEndBy) {
}

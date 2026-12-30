package com.kronos.benchmark.worker.client;

import com.kronos.benchmark.core.model.evidence.AuditStatus;
import java.time.Duration;
import java.time.Instant;

/**
 * An audit status with the time of the one call that brought it. Refused calls before it are not included, because
 * the server's clock is read during the successful one.
 *
 * @param sentAt    on our clock
 * @param roundTrip elapsed time, independent of any clock
 */
public record TimedStatus(AuditStatus status, Instant sentAt, Duration roundTrip) {
}

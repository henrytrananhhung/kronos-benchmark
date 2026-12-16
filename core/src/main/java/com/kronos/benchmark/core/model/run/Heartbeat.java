package com.kronos.benchmark.core.model.run;

import java.time.Duration;
import java.time.Instant;

/**
 * Sign of life of a worker that waits for requests. Information for people, never proof that a worker has stopped.
 *
 * @param runId the run it is working on, or null
 */
public record Heartbeat(Instant updatedAt, String runId) {

    public static final Duration INTERVAL = Duration.ofSeconds(5);
    private static final Duration FRESH = Duration.ofSeconds(20);

    public boolean isFresh(Instant now) {
        return updatedAt.plus(FRESH).isAfter(now);
    }
}

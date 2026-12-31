package com.kronos.benchmark.core.model.monitoring;

import java.time.Instant;
import java.util.List;

/**
 * Whether the monitor can read everything that an official run on Google Cloud needs, written while the run waits for the
 * worker (decision 108). The worker starts such a run only with a fresh answer for the current token of its request.
 *
 * @param token     of the {@link MonitoringRequest} it answers
 * @param ready     whether every required resource, also the computer of Kronos, can be read. An optional one that
 *                  cannot be read is among the resources, but does not count
 * @param resources what was found for each resource
 * @param problem   why it is not ready although every resource can be read, or null
 */
public record Readiness(
        String runId, String token, Instant checkedAt, boolean ready, List<ResourceAccess> resources,
        String problem) {

    public Readiness {
        resources = List.copyOf(resources);
    }
}

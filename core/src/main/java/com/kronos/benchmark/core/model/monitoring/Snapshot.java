package com.kronos.benchmark.core.model.monitoring;

import java.time.Instant;
import java.util.List;

/**
 * The configuration of a resource as Google described it at one moment. It is what was set then, which need not be what
 * was set during the load.
 *
 * @param revision the revision of a Cloud Run service, or null. A private name
 */
public record Snapshot(Instant capturedAt, String revision, List<Setting> settings) {

    public Snapshot {
        settings = List.copyOf(settings);
    }
}

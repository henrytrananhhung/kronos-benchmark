package com.kronos.benchmark.portal.model;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStatus;
import java.time.Instant;

/**
 * What the files say about one run.
 *
 * @param queued whether the request is still waiting for the worker, or being worked on
 * @param status null before the worker has written one
 */
public record RunRecord(
        String runId, String applicationId, String applicationName, Preset preset, Instant requestedAt, boolean queued,
        RunStatus status) {
}

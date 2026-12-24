package com.kronos.benchmark.portal.run.model;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStatus;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

/**
 * What the files say about one run.
 *
 * @param queued        whether the request is still waiting for the worker, or being worked on
 * @param status        null before the worker has written one
 * @param configuration the configuration that the run was started with, or null when it is not known
 * @param workloads     the workloads as the worker planned them, or an empty node before it has
 * @param baseUrl       the address in the configuration of the run, or null
 * @param settlement    how long the audit waits at most for the application to settle, in seconds, or null before the
 *                      worker has planned the run
 * @param ownership     who it belongs to and who may read its report, never null
 */
public record RunRecord(
        String runId, String applicationId, String applicationName, Preset preset, Instant requestedAt, boolean queued,
        RunStatus status, JsonNode configuration, JsonNode workloads, String baseUrl, Integer settlement,
        RunOwnership ownership) {
}

package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import java.time.Instant;

/**
 * One line of the history. Fields that are not known yet are null.
 *
 * @param official whether the preset is one of the fixed official workloads. A trial never is
 * @param size     for a trial, its size as the worker planned it, because a trial may have its own numbers
 */
public record RunSummary(
        String runId, String applicationId, String applicationName, Preset preset, Instant requestedAt, State state,
        Verdict verdict, boolean official, String size) {

    /** The state for the browser. QUEUED exists only here: the worker has not taken the request yet. */
    public enum State {
        QUEUED,
        RUNNING,
        FINISHED,
        NOT_STARTED
    }
}

package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import java.time.Instant;

/** One line of the history. Fields that are not known yet are null. */
public record RunSummary(
        String runId, String applicationId, String applicationName, Preset preset, Instant requestedAt, State state,
        Verdict verdict) {

    /** The state for the browser. QUEUED exists only here: the worker has not taken the request yet. */
    public enum State {
        QUEUED,
        RUNNING,
        FINISHED,
        NOT_STARTED
    }
}

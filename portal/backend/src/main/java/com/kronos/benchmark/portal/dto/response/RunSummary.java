package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import java.time.Instant;

/**
 * One line of the history. Fields that are not known yet are null.
 *
 * @param category trial, official or custom. Null when the preset is not known
 * @param official whether the run is official. A trial or a custom benchmark never is, also with official numbers
 * @param size     the size as the worker planned it, with the mix and the number of executions
 */
public record RunSummary(
        String runId, String applicationId, String applicationName, Preset preset, Preset.Category category,
        Instant requestedAt, State state, Verdict verdict, boolean official, String size) {

    /** The state for the browser. QUEUED exists only here: the worker has not taken the request yet. */
    public enum State {
        QUEUED,
        RUNNING,
        FINISHED,
        NOT_STARTED
    }
}

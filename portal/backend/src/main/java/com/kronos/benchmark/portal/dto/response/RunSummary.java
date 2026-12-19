package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import java.time.Instant;

/**
 * One line of the history. Fields that are not known yet are null. The application and its address are those of the
 * configuration that the run was started with.
 *
 * @param category trial, official or custom. Null when the preset is not known
 * @param official whether the run is official. A trial or a custom benchmark never is, also with official numbers
 * @param size     the size as the worker planned it, with the mix and the number of executions
 * @param verdict  of the benchmark. It does not depend on the cleanup
 * @param cleanup  whether the test data is gone. Null while the run is active, and for a run that was not started
 */
public record RunSummary(
        String runId, String applicationId, String applicationName, String baseUrl, Preset preset,
        Preset.Category category, Instant requestedAt, State state, Verdict verdict, boolean official, String size,
        CleanupState cleanup) {

    /** The state for the browser. QUEUED exists only here: the worker has not taken the request yet. */
    public enum State {
        QUEUED,
        RUNNING,
        FINISHED,
        NOT_STARTED
    }
}

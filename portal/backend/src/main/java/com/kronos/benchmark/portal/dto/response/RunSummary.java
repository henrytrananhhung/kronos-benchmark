package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.portal.model.Visibility;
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
 * @param owner    who the run belongs to, or null when that is not known
 * @param managed  whether the person asking may change, stop and clean up this run. Otherwise the report was shared: the
 *                 address and the state of the test data are then left out
 * @param startedBy who started the run. Only for those who manage it; null for everybody else
 * @param mayShare  whether the person may share the report or make it private again: the application's owner and
 *                  administrators. Somebody who only started the run may not
 */
public record RunSummary(
        String runId, String applicationId, String applicationName, String baseUrl, Preset preset,
        Preset.Category category, Instant requestedAt, State state, Verdict verdict, boolean official, String size,
        CleanupState cleanup, String owner, Visibility visibility, boolean managed, String startedBy,
        boolean mayShare) {

    /** The state for the browser. QUEUED exists only here: the worker has not taken the request yet. */
    public enum State {
        QUEUED,
        RUNNING,
        FINISHED,
        NOT_STARTED
    }
}

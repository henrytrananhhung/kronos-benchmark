package com.kronos.benchmark.portal.dto.run;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.PresetCategory;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.portal.model.run.Visibility;
import java.time.Instant;
import lombok.Builder;

/**
 * One line of the history. Fields that are not known yet are null. The application and its address are those of the
 * configuration that the run was started with.
 *
 * @param category trial, official or custom. Null when the preset is not known
 * @param official whether the run is official. A trial or a custom benchmark never is, also with official numbers
 * @param size     the size as the worker planned it, with the mix and the number of executions
 * @param shape    race or sustained load of a custom benchmark, as the worker planned it. Null for every other kind
 * @param verdict  of the benchmark. It does not depend on the cleanup
 * @param cleanup  whether the test data is gone. Null while the run is active, and for a run that was not started
 * @param owner    who the run belongs to, or null when that is not known
 * @param managed  whether the person sees the run itself, not only the copy of the report that its owner published: the
 *                 address and the state of the test data are left out of that copy
 * @param startedBy who started the run. Only for the owner, administrators and the person who started it
 * @param mayShare  whether the person may share the report or make it private again: the application's owner and
 *                  administrators
 * @param mayControl whether the person may stop the run and clean up its test data: the owner and administrators, and
 *                  who started an unfinished run
 * @param report    whether the person may read the full report: everybody with a role on the application (decision
 *                  106). False for the published copy, and for who started the run but has no role any more
 */
@Builder
public record RunSummary(
        String runId, String applicationId, String applicationName, String baseUrl, Preset preset,
        PresetCategory category, Instant requestedAt, State state, Verdict verdict, boolean official, String size, WorkloadType shape,
        CleanupState cleanup, String owner, Visibility visibility, boolean managed, String startedBy,
        boolean mayShare, boolean mayControl, boolean report) {

    /** The state for the browser. QUEUED exists only here: the worker has not taken the request yet. */
    public enum State {
        QUEUED,
        RUNNING,
        FINISHED,
        NOT_STARTED
    }
}

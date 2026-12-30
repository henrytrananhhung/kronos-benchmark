package com.kronos.benchmark.portal.dto.application;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.dto.monitoring.MonitoringStatus;
import com.kronos.benchmark.portal.model.application.AccessExclusion;
import com.kronos.benchmark.portal.model.application.ApplicationRole;
import com.kronos.benchmark.portal.model.application.EveryoneGrant;
import com.kronos.benchmark.portal.model.application.RoleGrant;
import java.time.Instant;
import java.util.List;
import lombok.Builder;

/**
 * @param revision names the saved text. Whoever saves a change sends it back, so that nothing is overwritten unseen
 * @param owner    who created the application, or null when that is not known
 * @param target   the destination of its load, and whether it may be used
 * @param valid    whether a benchmark can start with this configuration
 * @param keyNeeded whether seed, audit and cleanup need a management key
 * @param keySaved whether there is a management key for the current address. It may be kept although none is needed
 * @param issues   what is missing or wrong in the configuration
 * @param lastRuns the last runs of each preset that the person may open
 * @param managed  whether the person may change and delete it, its key, who may use it and the sharing of its reports:
 *                 the owner and administrators
 * @param role     the person's role on it and on all its runs (decision 106)
 * @param sharing  who else may use it. Only for those who manage it; null for everybody else
 * @param monitoring whether its infrastructure is monitored. Only for those who manage it, and null without a monitor
 */
@Builder
public record ApplicationSummary(
        String id, String name, String baseUrl, Instant updatedAt, String revision, String owner, ApplicationTarget target,
        boolean valid, boolean keyNeeded, boolean keySaved,
        List<ValidationIssue> issues, List<LastRun> lastRuns, boolean managed, ApplicationRole role,
        Sharing sharing, MonitoringStatus monitoring) {

    /** Who has a role besides the owner. */
    public record Sharing(
            List<RoleGrant> grants, EveryoneGrant everyone,
            List<AccessExclusion> excluded) {

        public static final Sharing NONE = new Sharing(List.of(), null, List.of());
    }

    /**
     * @param requestedAt when the run was started. Kronos cannot notice later changes inside the application
     * @param outdated    whether the configuration, apart from the name, or the management key has changed since
     */
    public record LastRun(String runId, Preset preset, Instant requestedAt, Verdict verdict, boolean outdated) {
    }
}

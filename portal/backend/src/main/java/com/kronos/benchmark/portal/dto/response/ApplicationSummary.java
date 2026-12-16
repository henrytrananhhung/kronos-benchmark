package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.time.Instant;
import java.util.List;

/**
 * @param valid    whether a benchmark can start with this configuration
 * @param keyNeeded whether seed, audit and cleanup need a management key
 * @param keySaved whether there is a management key for the current address. It may be kept although none is needed
 * @param issues   what is missing or wrong in the configuration
 * @param lastRuns the last finished run of each preset
 */
public record ApplicationSummary(
        String id, String name, String baseUrl, Instant updatedAt, boolean valid, boolean keyNeeded,
        boolean keySaved,
        List<ValidationIssue> issues, List<LastRun> lastRuns) {

    /**
     * @param requestedAt when the run was started. Kronos cannot notice later changes inside the application
     * @param outdated    whether the configuration, apart from the name, or the management key has changed since
     */
    public record LastRun(String runId, Preset preset, Instant requestedAt, Verdict verdict, boolean outdated) {
    }
}

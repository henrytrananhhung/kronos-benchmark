package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Asks the monitor for the measurements of one run. The portal writes it at the start of the run, completes it with the
 * load times after the end, and deletes it together with the report. Without its request a result must not exist.
 *
 * @param token      changes whenever the work has to begin again. The monitor drops whatever it did for an older one
 * @param target     what the settings named at that time, or null. Used only when the state is {@code INCLUDED}
 * @param executions null until the run has ended. Empty when no load was recorded
 * @param evidenceRequired whether the run is official on Google Cloud, so that the monitor proves before the start that
 *                         it can read everything ({@link Readiness}), and the portal asks again for what is missing
 *                         (decision 108). False in requests from before
 */
public record MonitoringRequest(
        String schemaVersion, String runId, String token, TargetState targetState, MonitoringTarget target,
        List<LoadWindow> executions,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) Boolean evidenceRequired) {

    /** Whether the infrastructure of the application takes part, besides that of Kronos. */
    public enum TargetState {
        NOT_SET_UP,
        /** No administrator had approved the project. */
        NOT_APPROVED,
        INCLUDED,
        /** The approval was withdrawn before the collection had finished. */
        WITHDRAWN
    }

    public MonitoringRequest {
        executions = executions == null ? null : List.copyOf(executions);
        // Absent in older files, and Jackson refuses a missing primitive.
        evidenceRequired = Boolean.TRUE.equals(evidenceRequired);
    }

    public MonitoringRequest(
            String schemaVersion, String runId, String token, TargetState targetState, MonitoringTarget target,
            List<LoadWindow> executions) {
        this(schemaVersion, runId, token, targetState, target, executions, false);
    }

    public MonitoringRequest with(List<LoadWindow> loads) {
        return new MonitoringRequest(schemaVersion, runId, token, targetState, target, loads, evidenceRequired);
    }

    public MonitoringRequest with(String newToken, TargetState state, MonitoringTarget newTarget) {
        return new MonitoringRequest(schemaVersion, runId, newToken, state, newTarget, executions, evidenceRequired);
    }
}

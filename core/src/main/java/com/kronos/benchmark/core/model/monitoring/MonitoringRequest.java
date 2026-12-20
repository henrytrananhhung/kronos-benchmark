package com.kronos.benchmark.core.model.monitoring;

import java.util.List;

/**
 * Asks the monitor for the measurements of one run. The portal writes it at the start of the run, completes it with the
 * load times after the end, and deletes it together with the report. Without its request a result must not exist.
 *
 * @param token      changes whenever the work has to begin again. The monitor drops whatever it did for an older one
 * @param target     what the settings named at that time, or null. Used only when the state is {@code INCLUDED}
 * @param executions null until the run has ended. Empty when no load was recorded
 */
public record MonitoringRequest(
        String schemaVersion, String runId, String token, TargetState targetState, MonitoringTarget target,
        List<LoadWindow> executions) {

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
    }

    public MonitoringRequest with(List<LoadWindow> loads) {
        return new MonitoringRequest(schemaVersion, runId, token, targetState, target, loads);
    }

    public MonitoringRequest with(String newToken, TargetState state, MonitoringTarget newTarget) {
        return new MonitoringRequest(schemaVersion, runId, newToken, state, newTarget, executions);
    }
}

package com.kronos.benchmark.portal.dto.monitoring;

import com.kronos.benchmark.core.model.monitoring.ExecutionMetrics;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Setting;
import java.time.Instant;
import java.util.List;

/**
 * The infrastructure evidence of one run. Every field is named here, and private names only in {@link Names}: whoever may
 * not see them gets null there, so a new field of the monitor is never shown by accident.
 *
 * @param status         of the application's resources
 * @param pending        whether something may still come, so that asking again makes sense
 * @param expectedAt     when the next attempt is due, or null
 * @param monitorRunning whether the monitor has given a sign of life
 * @param collectable    whether this person may ask for a collection now
 * @param kronos         the computer of Kronos, or null when it was not measured
 * @param executions     the load times and the load generator per second, also without any monitoring
 * @param official       the official record and the completeness of the evidence; null while the run is active
 */
public record InfrastructureResponse(
        Status status, boolean pending, Instant expectedAt, boolean monitorRunning, boolean collectable,
        List<Resource> resources, Resource kronos, List<MeasuredExecution> executions, OfficialStatus official) {

    public enum Status {
        /** This Kronos has no monitoring, as on one computer. */
        OFF,
        /** The run is older than the monitoring, or was started from the command line. */
        NOT_RECORDED,
        NOT_SET_UP,
        NOT_APPROVED,
        WITHDRAWN,
        /** The run has not ended. */
        WAITING,
        /** The run has ended without any load. */
        NO_LOAD,
        PENDING,
        COLLECTED,
        PARTIAL,
        UNAVAILABLE
    }

    /**
     * @param optional whether missing measurements of it change nothing in the official record of this run
     * @param label  a neutral name, such as "Cloud Run service 1"
     * @param names  only for the owner of the application and administrators, otherwise null
     * @param status {@code PENDING}, {@code COLLECTED}, {@code PARTIAL} or {@code UNAVAILABLE}
     * @param configurationChanged whether it was different after the load, or null when it was read only once
     */
    public record Resource(
            String id, ResourceType type, boolean optional, String label, Names names, Status status,
            List<Configuration> configurations, Boolean configurationChanged, MissingReason configurationProblem,
            List<ExecutionMetrics> executions) {
    }

    /** @param revision of a Cloud Run service when its configuration was read */
    public record Names(String projectId, String name, String region, String revision) {
    }

    /** @param moment when it was read. It is what was set at that moment, not a measurement of the load */
    /** @param readAgainAt later moments at which exactly the same configuration was read again */
    public record Configuration(Instant capturedAt, Moment moment, List<Setting> settings, List<Instant> readAgainAt) {
    }

    public enum Moment { BEFORE_LOAD, DURING_LOAD, AFTER_LOAD }
}

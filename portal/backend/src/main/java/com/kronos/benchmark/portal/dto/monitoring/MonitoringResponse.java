package com.kronos.benchmark.portal.dto.monitoring;

import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.portal.model.monitoring.HostingLocation;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * The monitoring settings of one application, for those who manage it.
 *
 * @param limits         how many resources of each kind can be named
 * @param grantCommands  what the owner of the project runs once, so that Kronos may read
 * @param revokeCommands what takes it back
 * @param monitorRunning whether the monitor has given a sign of life
 * @param checking       whether an access check still waits for its answer
 * @param check          the last answer, or null
 * @param where          where the application runs, or null when nobody said it (decision 108)
 * @param notPart        resources of the project that do not serve this application
 * @param confirmed      whether the confirmation is for the settings of now
 * @param notUsed        kinds that the confirmation says the application does not use, because Kronos could not look
 * @param apiDisabled    kinds that Kronos could not look for in the last check, because Google says that their API is
 *                       disabled in the project. Not the same as none found: the confirmation has to say them
 * @param unnamed        resources that Google lists in the project and that are neither named nor in {@code notPart}
 * @param officialProblems why an official run cannot start now; empty when it can
 */
@Builder
public record MonitoringResponse(
        MonitoringStatus status, String projectId, List<MonitoredResource> resources, String approvedBy,
        Instant approvedAt, Map<ResourceType, Integer> limits, List<String> grantCommands, List<String> revokeCommands,
        boolean monitorRunning, boolean checking, AccessCheckResult check, HostingLocation where, String platform,
        List<MonitoredResource> notPart, String confirmedBy, Instant confirmedAt, boolean confirmed,
        List<ResourceType> notUsed, String outsideApprovedBy, Instant outsideApprovedAt, List<ResourceType> apiDisabled,
        List<MonitoredResource> unnamed, List<String> officialProblems) {
}

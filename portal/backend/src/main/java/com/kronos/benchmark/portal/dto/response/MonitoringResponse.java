package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The monitoring settings of one application, for those who manage it.
 *
 * @param limits         how many resources of each kind can be named
 * @param grantCommands  what the owner of the project runs once, so that Kronos may read
 * @param revokeCommands what takes it back
 * @param monitorRunning whether the monitor has given a sign of life
 * @param checking       whether an access check still waits for its answer
 * @param check          the last answer, or null
 */
public record MonitoringResponse(
        MonitoringStatus status, String projectId, List<MonitoredResource> resources, String approvedBy,
        Instant approvedAt, Map<ResourceType, Integer> limits, List<String> grantCommands, List<String> revokeCommands,
        boolean monitorRunning, boolean checking, AccessCheckResult check) {
}

package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * The answer to an {@link AccessCheckRequest} with the same token.
 *
 * @param discovery what else the project holds, or null in answers from before decision 108
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccessCheckResult(
        String token, Instant checkedAt, List<ResourceAccess> resources, ProjectDiscovery discovery) {

    public AccessCheckResult {
        resources = List.copyOf(resources);
    }

    public AccessCheckResult(String token, Instant checkedAt, List<ResourceAccess> resources) {
        this(token, checkedAt, resources, null);
    }

    /** Whether every named resource can be read. */
    public boolean readable() {
        return resources.stream().allMatch(ResourceAccess::readable);
    }
}

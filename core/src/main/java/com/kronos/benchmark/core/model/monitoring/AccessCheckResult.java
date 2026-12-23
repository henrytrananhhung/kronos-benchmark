package com.kronos.benchmark.core.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The answer to an {@link AccessCheckRequest} with the same token.
 *
 * @param discovery what else the project holds, or null in answers from before decision 108
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccessCheckResult(String token, Instant checkedAt, List<Entry> resources, Discovery discovery) {

    /**
     * @param configuration why the configuration cannot be read, or null when it can
     * @param metrics       why the measurements cannot be read, or null when they can
     */
    public record Entry(MonitoredResource resource, MissingReason configuration, MissingReason metrics) {

        public boolean readable() {
            return configuration == null && metrics == null;
        }
    }

    /**
     * The resources that Google lists in the project, so that the portal can tell whether the application named all of
     * them (decision 108).
     *
     * @param found    every Cloud Run service, Cloud SQL instance and Redis instance that could be listed
     * @param linked   the Cloud SQL instances that the named Cloud Run services connect to
     * @param unlisted the kinds that could not be listed, with the reason
     */
    public record Discovery(List<MonitoredResource> found, List<Link> linked, Map<ResourceType, MissingReason> unlisted) {

        public Discovery {
            found = List.copyOf(found);
            linked = List.copyOf(linked);
            unlisted = Map.copyOf(unlisted);
        }
    }

    /**
     * @param service   the named Cloud Run service
     * @param projectId the project of the instance, which can be another one
     * @param instance  the ID of the Cloud SQL instance
     */
    public record Link(String service, String projectId, String instance) {
    }

    public AccessCheckResult {
        resources = List.copyOf(resources);
    }

    public AccessCheckResult(String token, Instant checkedAt, List<Entry> resources) {
        this(token, checkedAt, resources, null);
    }

    /** Whether every named resource can be read. */
    public boolean readable() {
        return resources.stream().allMatch(Entry::readable);
    }
}

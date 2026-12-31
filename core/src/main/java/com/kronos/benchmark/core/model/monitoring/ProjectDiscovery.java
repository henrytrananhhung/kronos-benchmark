package com.kronos.benchmark.core.model.monitoring;

import java.util.List;
import java.util.Map;

/**
 * The resources of the required kinds that Google lists in the project, so that the portal can tell whether the
 * application named all of them (decision 108). Answers of earlier versions also hold Redis instances, which nobody
 * reads any more.
 *
 * @param found    every Cloud Run service and Cloud SQL instance that could be listed
 * @param linked   the Cloud SQL instances that the named Cloud Run services connect to
 * @param unlisted the kinds that could not be listed, with the reason
 */
public record ProjectDiscovery(
        List<MonitoredResource> found, List<DatabaseLink> linked, Map<ResourceType, MissingReason> unlisted) {

    public ProjectDiscovery {
        found = List.copyOf(found);
        linked = List.copyOf(linked);
        unlisted = Map.copyOf(unlisted);
    }
}

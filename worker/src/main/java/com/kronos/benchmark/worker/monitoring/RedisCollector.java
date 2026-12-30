package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MetricGroup;
import com.kronos.benchmark.core.model.monitoring.MetricKind;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * A Memorystore for Redis instance (decision 108). Only sizes, limits and the use of the instance are read, never keys or
 * values. The names of the measurements follow Google's list for {@code redis_instance}; they were not yet read from a real
 * instance.
 */
final class RedisCollector extends ResourceCollector {

    private static final String PREFIX = "redis.googleapis.com/";

    private static final MetricInfo MEMORY = new MetricInfo("memory", "Memory in use", MetricGroup.MEMORY, "%",
            "memorySize", MetricKind.OBSERVED, true);
    private static final MetricInfo CLIENTS = new MetricInfo("clients", "Connected clients", MetricGroup.CONNECTIONS,
            "connections", "maxClients", MetricKind.OBSERVED, true);
    private static final MetricInfo COMMANDS = new MetricInfo("commands", "Commands", MetricGroup.TRAFFIC, "commands/s",
            null, MetricKind.DERIVED, true);
    private static final MetricInfo HITS = new MetricInfo("hitRatio", "Cache hit ratio", MetricGroup.TRAFFIC, "%", null,
            MetricKind.OBSERVED, false);
    private static final MetricInfo EVICTED = new MetricInfo("evicted", "Evicted keys", MetricGroup.MEMORY, "keys/s",
            "evictionPolicy", MetricKind.DERIVED, false);
    private static final MetricInfo NETWORK = new MetricInfo("network", "Network, both directions", MetricGroup.NETWORK,
            "MB/s", null, MetricKind.DERIVED, false);

    RedisCollector(GoogleClient client) {
        super(client);
    }

    @Override
    ResourceType type() {
        return ResourceType.REDIS;
    }

    @Override
    String probe() {
        return PREFIX + "stats/memory/usage_ratio";
    }

    @Override
    String filter(String projectId, MonitoredResource resource) {
        return "resource.type=\"redis_instance\" AND resource.labels.instance_id=\"" + path(projectId, resource) + "\"";
    }

    private static String path(String projectId, MonitoredResource resource) {
        return "projects/" + projectId + "/locations/" + resource.region() + "/instances/" + resource.name();
    }

    @Override
    Snapshot configuration(String projectId, MonitoredResource resource, Instant now) {
        JsonNode instance = client().get(client().addresses().redis(), "/v1/" + path(projectId, resource), Map.of());
        JsonNode configs = instance.path("redisConfigs");
        return new Snapshot(now, null, new SettingReader()
                .add("tier", "Tier", instance.path("tier"), null)
                .add("memorySize", "Memory", instance.path("memorySizeGb"), "GB")
                .add("version", "Version", instance.path("redisVersion"), null)
                .add("replicas", "Read replicas", instance.path("replicaCount"), null)
                .add("evictionPolicy", "Eviction policy", configs.path("maxmemory-policy"), null)
                // Without this setting the limit depends on the size of the instance. It is left out then, never guessed.
                .add("maxClients", "Maximum clients", configs.path("maxclients"), "connections")
                .list());
    }

    @Override
    List<Metric> metrics(String projectId, MonitoredResource resource, Minutes minutes, MissingReason empty) {
        List<Metric> all = new ArrayList<>();
        add(all, List.of(MEMORY), () -> List.of(MEMORY.average(minutes,
                read(projectId, resource, PREFIX + "stats/memory/usage_ratio", "ALIGN_MEAN", minutes).sums(),
                MetricInfo.PERCENT, empty)));
        add(all, List.of(CLIENTS), () -> List.of(CLIENTS.average(minutes,
                read(projectId, resource, PREFIX + "clients/connected", "ALIGN_MAX", minutes).sums(), 1, empty)));
        add(all, List.of(COMMANDS), () -> List.of(COMMANDS.average(minutes,
                read(projectId, resource, PREFIX + "commands/calls", "ALIGN_DELTA", minutes).sums(),
                MetricInfo.PER_SECOND, empty)));
        add(all, List.of(HITS), () -> List.of(HITS.average(minutes,
                read(projectId, resource, PREFIX + "stats/cache_hit_ratio", "ALIGN_MEAN", minutes).sums(),
                MetricInfo.PERCENT, empty)));
        add(all, List.of(EVICTED), () -> List.of(EVICTED.average(minutes,
                read(projectId, resource, PREFIX + "stats/evicted_keys", "ALIGN_DELTA", minutes).sums(),
                MetricInfo.PER_SECOND, empty)));
        add(all, List.of(NETWORK), () -> List.of(NETWORK.average(minutes,
                read(projectId, resource, PREFIX + "stats/network_traffic", "ALIGN_DELTA", minutes).sums(),
                MetricInfo.MEGABYTES_PER_SECOND, empty)));
        return all;
    }

    @Override
    List<MonitoredResource> list(String projectId) {
        List<MonitoredResource> found = new ArrayList<>();
        pages(client().addresses().redis(), "/v1/projects/" + projectId + "/locations/-/instances", "instances",
                instance -> located(instance.path("name").asString(""), "instances")
                        .ifPresent(named -> found.add(new MonitoredResource(type(), named.name(), named.region()))));
        return found;
    }
}

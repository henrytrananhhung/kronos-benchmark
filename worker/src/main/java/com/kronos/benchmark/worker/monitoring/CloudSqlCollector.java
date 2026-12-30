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
import java.util.SortedMap;
import tools.jackson.databind.JsonNode;

/** A Cloud SQL instance with all its databases, whoever uses them. */
final class CloudSqlCollector extends ResourceCollector {

    private static final String PREFIX = "cloudsql.googleapis.com/database/";

    private static final MetricInfo CONNECTIONS = new MetricInfo("connections", "Connections", MetricGroup.CONNECTIONS,
            "connections", "maxConnections", MetricKind.OBSERVED, true);
    private static final MetricInfo ACTIVE = new MetricInfo("activeConnections", "Connections that run a statement",
            MetricGroup.CONNECTIONS, "connections", "maxConnections", MetricKind.OBSERVED, false);

    /** Measurements that need no more than one question each. */
    private record Simple(MetricInfo info, String metric, String aligner, double scale) {
    }

    private static final List<Simple> LOAD = List.of(
            new Simple(new MetricInfo("cpu", "CPU", MetricGroup.CPU, "%", "tier", MetricKind.OBSERVED, true),
                    "cpu/utilization", "ALIGN_MEAN", MetricInfo.PERCENT),
            new Simple(new MetricInfo("memory", "Memory", MetricGroup.MEMORY, "%", "tier", MetricKind.OBSERVED, true),
                    "memory/utilization", "ALIGN_MEAN", MetricInfo.PERCENT));
    private static final List<Simple> DISK = List.of(
            new Simple(new MetricInfo("disk", "Disk space in use", MetricGroup.DISK, "%", "diskSize",
                    MetricKind.OBSERVED, false), "disk/utilization", "ALIGN_MEAN", MetricInfo.PERCENT),
            disk("diskRead", "Disk, read", "MB/s", "read_bytes_count", MetricInfo.MEGABYTES_PER_SECOND),
            disk("diskWritten", "Disk, written", "MB/s", "write_bytes_count", MetricInfo.MEGABYTES_PER_SECOND),
            disk("diskReads", "Disk, read operations", "operations/s", "read_ops_count", MetricInfo.PER_SECOND),
            disk("diskWrites", "Disk, write operations", "operations/s", "write_ops_count", MetricInfo.PER_SECOND));

    CloudSqlCollector(GoogleClient client) {
        super(client);
    }

    private static Simple disk(String id, String label, String unit, String metric, double scale) {
        return new Simple(new MetricInfo(id, label, MetricGroup.DISK, unit, null, MetricKind.DERIVED, false),
                "disk/" + metric, "ALIGN_DELTA", scale);
    }

    @Override
    ResourceType type() {
        return ResourceType.CLOUD_SQL;
    }

    @Override
    String probe() {
        return PREFIX + "cpu/utilization";
    }

    @Override
    String filter(String projectId, MonitoredResource resource) {
        return "resource.type=\"cloudsql_database\" AND resource.labels.database_id=\"" + projectId + ":"
                + resource.name() + "\"";
    }

    @Override
    Snapshot configuration(String projectId, MonitoredResource resource, Instant now) {
        JsonNode instance = client().get(client().addresses().sqlAdmin(),
                "/v1/projects/" + projectId + "/instances/" + resource.name(), Map.of());
        JsonNode settings = instance.path("settings");
        SettingReader read = new SettingReader()
                .add("engine", "Engine", instance.path("databaseVersion"), null)
                .add("edition", "Edition", settings.path("edition"), null)
                .add("tier", "Machine", settings.path("tier"), null)
                .add("availability", "Availability", settings.path("availabilityType"), null)
                .add("diskType", "Disk type", settings.path("dataDiskType"), null)
                .add("diskSize", "Disk size", settings.path("dataDiskSizeGb"), "GB");
        // Without this flag the limit depends on the engine and the memory. It is left out then, never guessed.
        for (JsonNode flag : settings.path("databaseFlags")) {
            if ("max_connections".equals(flag.path("name").asString(""))) {
                read.add("maxConnections", "Maximum connections", flag.path("value"), "connections");
            }
        }
        return new Snapshot(now, null, read.list());
    }

    @Override
    List<MonitoredResource> list(String projectId) {
        List<MonitoredResource> found = new ArrayList<>();
        pages(client().addresses().sqlAdmin(), "/v1/projects/" + projectId + "/instances", "items", instance -> {
            String name = instance.path("name").asString("");
            if (name.matches("[a-z][a-z0-9-]{0,95}")) {
                found.add(new MonitoredResource(type(), name, null));
            }
        });
        return found;
    }

    @Override
    List<Metric> metrics(String projectId, MonitoredResource resource, Minutes minutes, MissingReason empty) {
        List<Metric> all = new ArrayList<>();
        LOAD.forEach(simple -> add(all, simple, projectId, resource, minutes, empty));
        add(all, List.of(CONNECTIONS), () -> {
            // Only PostgreSQL has the first, with one line per database. The other engines have the second.
            SortedMap<Instant, Double> backends =
                    read(projectId, resource, PREFIX + "postgresql/num_backends", "ALIGN_MAX", minutes).sums();
            return List.of(CONNECTIONS.average(minutes, backends.isEmpty()
                    ? read(projectId, resource, PREFIX + "network/connections", "ALIGN_MAX", minutes).sums()
                    : backends, 1, empty));
        });
        add(all, List.of(ACTIVE), () -> {
            TimeSeries states =
                    read(projectId, resource, PREFIX + "postgresql/num_backends_by_state", "ALIGN_MAX", minutes);
            return List.of(ACTIVE.average(minutes, MetricInfo.zeroWhereAbsent(
                    states.sums(labels -> "active".equals(labels.get("state"))), states.sums()), 1, empty));
        });
        DISK.forEach(simple -> add(all, simple, projectId, resource, minutes, empty));
        return all;
    }

    private void add(List<Metric> all, Simple simple, String projectId, MonitoredResource resource, Minutes minutes,
            MissingReason empty) {
        add(all, List.of(simple.info()), () -> List.of(simple.info().average(minutes,
                read(projectId, resource, PREFIX + simple.metric(), simple.aligner(), minutes).sums(), simple.scale(),
                empty)));
    }
}

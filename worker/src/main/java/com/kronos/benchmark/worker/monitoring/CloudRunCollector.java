package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.DatabaseLink;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MetricGroup;
import com.kronos.benchmark.core.model.monitoring.MetricKind;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.SortedMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;

/**
 * A Cloud Run service with all its revisions. Google counts every request of the service: also the warm-up, Seed, Audit
 * and anybody else who uses it at the same time.
 */
final class CloudRunCollector extends ResourceCollector {

    private static final String PREFIX = "run.googleapis.com/";
    private static final String REQUEST_COUNT = PREFIX + "request_count";
    private static final List<String> ANSWER_CLASSES = List.of("2xx", "3xx", "4xx", "5xx");

    private static final MetricInfo REQUESTS =
            new MetricInfo("requests", "Requests", MetricGroup.TRAFFIC, "requests/s", null, MetricKind.DERIVED, true);
    private static final MetricInfo ERRORS = new MetricInfo("errorShare", "Share of 5xx answers",
            MetricGroup.TRAFFIC, "%", null, MetricKind.DERIVED, false);
    private static final MetricInfo LATENCY_MEAN = latency("latencyMean", "Latency, mean", MetricKind.OBSERVED);
    private static final MetricInfo LATENCY_P50 = latency("latencyP50", "Latency, p50", MetricKind.ESTIMATED);
    private static final MetricInfo LATENCY_P95 = latency("latencyP95", "Latency, p95", MetricKind.ESTIMATED);
    private static final MetricInfo LATENCY_P99 = latency("latencyP99", "Latency, p99", MetricKind.ESTIMATED);
    private static final MetricInfo INSTANCES = new MetricInfo("instances", "Instances, active and idle",
            MetricGroup.INSTANCES, "instances", "maxInstances", MetricKind.DERIVED, true);
    private static final MetricInfo ACTIVE = new MetricInfo("activeInstances", "Active instances",
            MetricGroup.INSTANCES, "instances", "maxInstances", MetricKind.OBSERVED, false);
    private static final MetricInfo CONCURRENCY = new MetricInfo("concurrency", "Concurrent requests per instance, mean",
            MetricGroup.INSTANCES, "requests", "concurrency", MetricKind.OBSERVED, false);
    private static final MetricInfo CONCURRENCY_P99 = new MetricInfo("concurrencyP99",
            "Concurrent requests per instance, p99", MetricGroup.INSTANCES, "requests", "concurrency",
            MetricKind.ESTIMATED, false);
    private static final MetricInfo CPU =
            new MetricInfo("cpu", "CPU per instance, mean", MetricGroup.CPU, "%", "cpu", MetricKind.OBSERVED, true);
    private static final MetricInfo CPU_P99 =
            new MetricInfo("cpuP99", "CPU per instance, p99", MetricGroup.CPU, "%", "cpu", MetricKind.ESTIMATED, false);
    private static final MetricInfo MEMORY = new MetricInfo("memory", "Memory per instance, mean",
            MetricGroup.MEMORY, "%", "memory", MetricKind.OBSERVED, true);
    private static final MetricInfo MEMORY_P99 = new MetricInfo("memoryP99", "Memory per instance, p99",
            MetricGroup.MEMORY, "%", "memory", MetricKind.ESTIMATED, false);

    CloudRunCollector(GoogleClient client) {
        super(client);
    }

    private static MetricInfo answers(String name) {
        return new MetricInfo("answers" + name, "Answers " + name, MetricGroup.TRAFFIC, "requests/s", null,
                MetricKind.DERIVED, false);
    }

    private static MetricInfo latency(String id, String label, MetricKind kind) {
        return new MetricInfo(id, label, MetricGroup.LATENCY, "ms", null, kind, false);
    }

    @Override
    ResourceType type() {
        return ResourceType.CLOUD_RUN;
    }

    @Override
    String probe() {
        return REQUEST_COUNT;
    }

    @Override
    String filter(String projectId, MonitoredResource resource) {
        return "resource.type=\"cloud_run_revision\" AND resource.labels.service_name=\"" + resource.name()
                + "\" AND resource.labels.location=\"" + resource.region() + "\"";
    }

    @Override
    Snapshot configuration(String projectId, MonitoredResource resource, Instant now) {
        JsonNode service = client().get(client().addresses().run(), "/v2/projects/" + projectId + "/locations/"
                + resource.region() + "/services/" + resource.name(), Map.of());
        JsonNode template = service.path("template");
        JsonNode container = servingContainer(template.path("containers"));
        JsonNode resources = container.path("resources");
        SettingReader settings = new SettingReader()
                .add("cpu", "CPU per instance", cpu(resources.at("/limits/cpu").asString("")), "vCPU")
                .add("memory", "Memory per instance", resources.at("/limits/memory"), null)
                .add("concurrency", "Requests at the same time per instance",
                        template.path("maxInstanceRequestConcurrency"), null)
                // Absent means zero: Google leaves zeros out.
                .add("minInstances", "Minimum instances",
                        String.valueOf(limits(service, template, "minInstanceCount").max().orElse(0)), null)
                .add("maxInstances", "Maximum instances",
                        text(limits(service, template, "maxInstanceCount").min()), null)
                .add("cpuAllocation", "CPU allocation",
                        resources.path("cpuIdle").asBoolean(false) ? "only-during-requests" : "always", null)
                .add("startupBoost", "Startup CPU boost",
                        resources.path("startupCpuBoost").asBoolean(false) ? "on" : "off", null)
                .add("containers", "Containers per instance", severalOf(template.path("containers")), null)
                .add("revisions", "Revisions with traffic", severalOf(service.path("trafficStatuses")), null);
        String revision = service.path("latestReadyRevision").asString("");
        return new Snapshot(now, revision.isEmpty() ? null : revision.substring(revision.lastIndexOf('/') + 1),
                settings.list());
    }

    @Override
    List<MonitoredResource> list(String projectId) {
        List<MonitoredResource> found = new ArrayList<>();
        pages(client().addresses().run(), "/v2/projects/" + projectId + "/locations/-/services", "services",
                service -> located(service.path("name").asString(""), "services")
                        .ifPresent(named -> found.add(new MonitoredResource(type(), named.name(), named.region()))));
        return found;
    }

    /**
     * The Cloud SQL instances that a service connects to through Google's connector, as {@code project:region:instance}.
     * A connection by address is not visible here; the owner's confirmation covers it (decision 108).
     */
    List<DatabaseLink> links(String projectId, MonitoredResource resource) {
        JsonNode service = client().get(client().addresses().run(), "/v2/projects/" + projectId + "/locations/"
                + resource.region() + "/services/" + resource.name(), Map.of());
        List<DatabaseLink> links = new ArrayList<>();
        for (JsonNode volume : service.path("template").path("volumes")) {
            for (JsonNode instance : volume.path("cloudSqlInstance").path("instances")) {
                String[] parts = instance.asString("").split(":");
                if (parts.length == 3 && parts[0].matches("[a-z][a-z0-9-]{4,28}[a-z0-9]")
                        && parts[2].matches("[a-z][a-z0-9-]{0,95}")) {
                    links.add(new DatabaseLink(resource.name(), parts[0], parts[2]));
                }
            }
        }
        return links;
    }

    /** The one with a port takes the requests; the others help it. */
    private static JsonNode servingContainer(JsonNode containers) {
        for (JsonNode container : containers) {
            if (!container.path("ports").isEmpty()) {
                return container;
            }
        }
        return containers.path(0);
    }

    /** "2", or "500m" for half of one. */
    private static String cpu(String value) {
        return value.matches("\\d{1,6}m") ? new BigDecimal(value.substring(0, value.length() - 1)).movePointLeft(3)
                .stripTrailingZeros().toPlainString() : value;
    }

    /** Both the service and its revision can have such a limit. */
    private static IntStream limits(JsonNode service, JsonNode template, String name) {
        return Stream.of(service, template).mapToInt(node -> node.path("scaling").path(name).asInt(0))
                .filter(limit -> limit > 0);
    }

    private static String text(OptionalInt number) {
        return number.isEmpty() ? null : String.valueOf(number.getAsInt());
    }

    private static String severalOf(JsonNode list) {
        return list.size() > 1 ? String.valueOf(list.size()) : null;
    }

    @Override
    List<Metric> metrics(String projectId, MonitoredResource resource, Minutes minutes, MissingReason empty) {
        List<Metric> all = new ArrayList<>();
        List<MetricInfo> traffic = new ArrayList<>(List.of(REQUESTS, ERRORS));
        ANSWER_CLASSES.forEach(name -> traffic.add(answers(name)));
        add(all, traffic, () -> {
            TimeSeries counts = read(projectId, resource, REQUEST_COUNT, "ALIGN_DELTA", minutes);
            SortedMap<Instant, Double> total = counts.sums();
            List<Metric> metrics = new ArrayList<>();
            metrics.add(REQUESTS.average(minutes, total, MetricInfo.PER_SECOND, empty));
            metrics.add(ERRORS.share(minutes, ofClass(counts, "5xx"), total, empty));
            // A class that does not occur in a minute with requests was zero then.
            ANSWER_CLASSES.forEach(name -> metrics.add(answers(name).average(minutes,
                    MetricInfo.zeroWhereAbsent(ofClass(counts, name), total), MetricInfo.PER_SECOND, empty)));
            return metrics;
        });
        add(all, List.of(LATENCY_MEAN, LATENCY_P50, LATENCY_P95, LATENCY_P99), () -> {
            SortedMap<Instant, Distribution> latencies =
                    read(projectId, resource, PREFIX + "request_latencies", "ALIGN_DELTA", minutes).distributions();
            return List.of(LATENCY_MEAN.mean(minutes, latencies, 1, empty),
                    LATENCY_P50.percentile(minutes, latencies, 0.50, 1, empty),
                    LATENCY_P95.percentile(minutes, latencies, 0.95, 1, empty),
                    LATENCY_P99.percentile(minutes, latencies, 0.99, 1, empty));
        });
        add(all, List.of(INSTANCES, ACTIVE), () -> {
            // One line for each state of each revision. They are added per minute, before the highest minute is chosen.
            TimeSeries instances = read(projectId, resource, PREFIX + "container/instance_count", "ALIGN_MAX", minutes);
            SortedMap<Instant, Double> total = instances.sums();
            return List.of(INSTANCES.average(minutes, total, 1, empty),
                    ACTIVE.average(minutes, MetricInfo.zeroWhereAbsent(
                            instances.sums(labels -> "active".equals(labels.get("state"))), total), 1, empty));
        });
        perInstance(all, projectId, resource, "max_request_concurrencies", CONCURRENCY, CONCURRENCY_P99, 1, minutes,
                empty);
        perInstance(all, projectId, resource, "cpu/utilizations", CPU, CPU_P99, MetricInfo.PERCENT, minutes, empty);
        perInstance(all, projectId, resource, "memory/utilizations", MEMORY, MEMORY_P99, MetricInfo.PERCENT, minutes,
                empty);
        return all;
    }

    private static SortedMap<Instant, Double> ofClass(TimeSeries counts, String name) {
        return counts.sums(labels -> name.equals(labels.get("response_code_class")));
    }

    private void perInstance(List<Metric> all, String projectId, MonitoredResource resource, String metric,
            MetricInfo mean, MetricInfo p99, double scale, Minutes minutes, MissingReason empty) {
        add(all, List.of(mean, p99), () -> {
            SortedMap<Instant, Distribution> values =
                    read(projectId, resource, PREFIX + "container/" + metric, "ALIGN_DELTA", minutes).distributions();
            return List.of(mean.mean(minutes, values, scale, empty),
                    p99.percentile(minutes, values, 0.99, scale, empty));
        });
    }
}

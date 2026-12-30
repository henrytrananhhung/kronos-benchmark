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

/**
 * The computer that sends the load, as Google sees it from outside. It knows itself, so nobody names it, and neither its
 * project nor its name is kept.
 */
final class KronosVmCollector extends ResourceCollector {

    private static final String PREFIX = "compute.googleapis.com/";
    private static final String CPU_USE = PREFIX + "instance/cpu/utilization";

    private static final MetricInfo CPU =
            new MetricInfo("cpu", "CPU of the computer", MetricGroup.CPU, "%", "machineType", MetricKind.OBSERVED, true);
    private static final MetricInfo RECEIVED =
            new MetricInfo("received", "Network, received", MetricGroup.NETWORK, "MB/s", null, MetricKind.DERIVED, true);
    private static final MetricInfo SENT =
            new MetricInfo("sent", "Network, sent", MetricGroup.NETWORK, "MB/s", null, MetricKind.DERIVED, true);
    /** Also missing when the gateway has nothing to report, so a collection is complete without it. */
    private static final MetricInfo DROPPED = new MetricInfo("natDrops", "Packets dropped by Cloud NAT",
            MetricGroup.NETWORK, "packets", null, MetricKind.OBSERVED, false);

    KronosVmCollector(GoogleClient client) {
        super(client);
    }

    @Override
    ResourceType type() {
        return ResourceType.KRONOS_VM;
    }

    @Override
    String probe() {
        return CPU_USE;
    }

    @Override
    String filter(String projectId, MonitoredResource resource) {
        return "resource.type=\"gce_instance\" AND resource.labels.instance_id=\"" + client().metadata("instance/id")
                + "\"";
    }

    /** Its measurements are in the project of Kronos, which it knows itself. */
    @Override
    void requireReadable(String projectId, MonitoredResource resource, Instant now) {
        super.requireReadable(client().metadata("project/project-id"), resource, now);
    }

    @Override
    Snapshot configuration(String projectId, MonitoredResource resource, Instant now) {
        String type = client().metadata("instance/machine-type");
        return new Snapshot(now, null, new SettingReader()
                .add("machineType", "Machine", type.substring(type.lastIndexOf('/') + 1), null).list());
    }

    @Override
    List<Metric> metrics(String projectId, MonitoredResource resource, Minutes minutes, MissingReason empty) {
        List<Metric> all = new ArrayList<>();
        add(all, List.of(CPU), () -> List.of(CPU.average(minutes, own(CPU_USE, "ALIGN_MEAN", minutes).sums(),
                MetricInfo.PERCENT, empty)));
        add(all, List.of(RECEIVED), () -> List.of(RECEIVED.average(minutes,
                own(PREFIX + "instance/network/received_bytes_count", "ALIGN_DELTA", minutes).sums(),
                MetricInfo.MEGABYTES_PER_SECOND, empty)));
        add(all, List.of(SENT), () -> List.of(SENT.average(minutes,
                own(PREFIX + "instance/network/sent_bytes_count", "ALIGN_DELTA", minutes).sums(),
                MetricInfo.MEGABYTES_PER_SECOND, empty)));
        add(all, List.of(DROPPED), () -> List.of(DROPPED.total(minutes,
                own(PREFIX + "nat/dropped_sent_packets_count", "ALIGN_DELTA", minutes).sums(), empty)));
        return all;
    }

    private TimeSeries own(String metric, String aligner, Minutes minutes) {
        return read(client().metadata("project/project-id"), null, metric, aligner, minutes);
    }
}

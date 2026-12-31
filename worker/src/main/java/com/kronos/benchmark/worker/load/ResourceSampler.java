package com.kronos.benchmark.worker.load;

import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.LoadTiming;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Watches k6, the computer and the network of this container, from the information of Linux: once per second, and once
 * more when k6 has ended. A race takes less than a second, so without this last reading it would not be seen.
 */
final class ResourceSampler implements AutoCloseable {

    /** Linux reports CPU time in hundredths of a second on all supported platforms. */
    private static final double TICKS_PER_SECOND = 100;
    /** Linux counts processor time in steps of 10 ms, so a share of a shorter time would be mostly rounding. */
    private static final double SHORTEST_FOR_CPU = 0.1;

    private final Path proc;
    private final int processors = Runtime.getRuntime().availableProcessors();
    private final List<GeneratorSample> samples = new ArrayList<>();
    private final Thread thread;
    private volatile boolean running = true;
    private LinuxCounters first;
    private LinuxCounters last;
    private long lastNanos;
    /** Null where this system has no such information. */
    private final Long endedTicksBefore;
    private Double peakMemoryMegabytes;

    ResourceSampler(long processId) {
        this(Path.of("/proc"), processId);
    }

    ResourceSampler(Path proc, long processId) {
        this.proc = proc;
        this.endedTicksBefore = endedTicks();
        this.thread = Thread.ofPlatform().daemon().name("k6-usage").start(() -> sample(processId));
    }

    /** Ends the sampling after the end of k6, so that everything it has collected can be read. */
    @Override
    public void close() {
        running = false;
        thread.interrupt();
        try {
            thread.join(Duration.ofSeconds(5));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        addEnd();
    }

    /** What happened between the last full second and the end of k6. */
    private synchronized void addEnd() {
        Long ended = endedTicks();
        if (first != null && endedTicksBefore != null && ended != null) {
            add(LinuxCounters.afterEnd(proc, ended - endedTicksBefore));
        }
    }

    private Long endedTicks() {
        try {
            return LinuxCounters.endedTicks(proc);
        } catch (IOException e) {
            return null;
        }
    }

    private void sample(long processId) {
        while (running) {
            try {
                add(LinuxCounters.read(proc, processId));
                Thread.sleep(Duration.ofSeconds(1));
            } catch (IOException | InterruptedException e) {
                // k6 has ended, or this system has no such information.
                return;
            }
        }
    }

    private synchronized void add(LinuxCounters now) {
        long nanos = System.nanoTime();
        if (last != null) {
            samples.add(between(last, now, (nanos - lastNanos) / 1e9, processors, System.currentTimeMillis()));
        } else {
            first = now;
        }
        last = now;
        lastNanos = nanos;
        peakMemoryMegabytes = now.k6PeakMegabytes() == null ? peakMemoryMegabytes : now.k6PeakMegabytes();
    }

    static GeneratorSample between(
            LinuxCounters before, LinuxCounters now, double seconds, int processors, long millis) {
        LinuxCounters.Cpu old = before.machine();
        LinuxCounters.Cpu cpu = now.machine();
        boolean longEnough = seconds >= SHORTEST_FOR_CPU;
        boolean traffic = before.traffic() != null && now.traffic() != null;
        boolean tcp = before.tcp() != null && now.tcp() != null;
        return new GeneratorSample(millis,
                !longEnough || old == null || cpu == null || cpu.total() <= old.total() || cpu.busy() < old.busy() ? null
                        : round(100.0 * (cpu.busy() - old.busy()) / (cpu.total() - old.total())),
                round(now.machineMemoryPercent()),
                longEnough && now.k6Ticks() >= before.k6Ticks()
                        ? round((now.k6Ticks() - before.k6Ticks()) / TICKS_PER_SECOND / seconds / processors * 100) : null,
                round(now.k6Megabytes()),
                traffic ? increase(before.traffic().received(), now.traffic().received()) : null,
                traffic ? increase(before.traffic().sent(), now.traffic().sent()) : null,
                tcp ? increase(before.tcp().retransmitted(), now.tcp().retransmitted()) : null,
                tcp ? increase(before.tcp().failedConnections(), now.tcp().failedConnections()) : null,
                tcp ? now.tcp().connections() : null);
    }

    /** Null when a counter is lower than before: it started again, so the difference says nothing. */
    private static Long increase(long before, long now) {
        return now >= before ? now - before : null;
    }

    synchronized List<GeneratorSample> samples() {
        return List.copyOf(samples);
    }

    /** @param summary null when k6 did not finish normally */
    synchronized GeneratorUsage usage(int exitCode, LoadTiming timing, K6Summary summary,
            Map<TransportError, Long> transportErrors) {
        return new GeneratorUsage(exitCode, peak(samples, GeneratorSample::k6CpuPercent), round(peakMemoryMegabytes),
                processors, average(samples, timing, GeneratorSample::k6CpuPercent), machine(samples, timing),
                network(), summary == null ? null : summary.peakVUs(), transportErrors);
    }

    private static GeneratorUsage.Machine machine(List<GeneratorSample> samples, LoadTiming timing) {
        Double peak = peak(samples, GeneratorSample::machineCpuPercent);
        return peak == null ? null
                : new GeneratorUsage.Machine(average(samples, timing, GeneratorSample::machineCpuPercent), peak,
                        average(samples, timing, GeneratorSample::machineMemoryPercent),
                        peak(samples, GeneratorSample::machineMemoryPercent));
    }

    private GeneratorUsage.Network network() {
        if (samples.isEmpty() || first.traffic() == null || last.traffic() == null || first.tcp() == null
                || last.tcp() == null) {
            return null;
        }
        Long received = increase(first.traffic().received(), last.traffic().received());
        Long sent = increase(first.traffic().sent(), last.traffic().sent());
        Long segments = increase(first.tcp().sentSegments(), last.tcp().sentSegments());
        Long retransmitted = increase(first.tcp().retransmitted(), last.tcp().retransmitted());
        Long failed = increase(first.tcp().failedConnections(), last.tcp().failedConnections());
        if (received == null || sent == null || segments == null || retransmitted == null || failed == null) {
            return null;
        }
        return new GeneratorUsage.Network(received, sent, segments, retransmitted, failed,
                samples.stream().map(GeneratorSample::connections).filter(Objects::nonNull)
                        .mapToLong(Long::longValue).max().orElse(0));
    }

    private static Double peak(List<GeneratorSample> samples, Function<GeneratorSample, Double> value) {
        return samples.stream().map(value).filter(Objects::nonNull).max(Double::compare).orElse(null);
    }

    /** Over the measured part alone, which the warm-up would dilute. */
    static Double average(
            List<GeneratorSample> samples, LoadTiming timing, Function<GeneratorSample, Double> value) {
        if (timing.measuredFrom() == null) {
            return null;
        }
        List<Double> measured = samples.stream()
                .filter(sample -> sample.at() >= timing.measuredFrom().toEpochMilli()
                        && sample.at() <= timing.measuredTo().toEpochMilli())
                .map(value).filter(Objects::nonNull).toList();
        return measured.isEmpty() ? null
                : round(measured.stream().mapToDouble(Double::doubleValue).sum() / measured.size());
    }

    private static Double round(Double value) {
        return value == null ? null : Math.round(value * 10) / 10.0;
    }
}

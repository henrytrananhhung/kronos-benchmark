package com.kronos.benchmark.worker.load;

import com.kronos.benchmark.worker.result.GeneratorUsage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** Watches CPU and memory of k6 once per second, from the process information of Linux. */
final class ResourceSampler implements AutoCloseable {

    /** Linux reports CPU time in hundredths of a second on all supported platforms. */
    private static final double TICKS_PER_SECOND = 100;
    /** Positions after the process name in /proc/PID/stat. */
    private static final int USER_TIME = 11;
    private static final int SYSTEM_TIME = 12;

    private final Path process;
    private final int processors = Runtime.getRuntime().availableProcessors();
    private final Thread thread;
    private volatile boolean running = true;
    private volatile Double peakCpuPercent;
    private volatile Double peakMemoryMegabytes;

    ResourceSampler(long processId) {
        this.process = Path.of("/proc", String.valueOf(processId));
        this.thread = Thread.ofPlatform().daemon().name("k6-usage").start(this::sample);
    }

    GeneratorUsage usage(int exitCode) {
        return new GeneratorUsage(exitCode, round(peakCpuPercent), round(peakMemoryMegabytes), processors);
    }

    @Override
    public void close() {
        running = false;
        thread.interrupt();
    }

    private void sample() {
        long lastTicks = -1;
        long lastNanos = 0;
        while (running) {
            try {
                long ticks = cpuTicks();
                long now = System.nanoTime();
                if (lastTicks >= 0) {
                    double seconds = (now - lastNanos) / 1e9;
                    double percent = (ticks - lastTicks) / TICKS_PER_SECOND / seconds / processors * 100;
                    peakCpuPercent = peakCpuPercent == null ? percent : Math.max(peakCpuPercent, percent);
                }
                lastTicks = ticks;
                lastNanos = now;
                peakMemoryMegabytes = peakMemory();
                Thread.sleep(Duration.ofSeconds(1));
            } catch (IOException | InterruptedException e) {
                // k6 has ended, or this system has no such information.
                return;
            }
        }
    }

    private long cpuTicks() throws IOException {
        String line = Files.readString(process.resolve("stat"));
        // The process name is in brackets and may contain spaces.
        String[] fields = line.substring(line.lastIndexOf(')') + 2).split(" ");
        return Long.parseLong(fields[USER_TIME]) + Long.parseLong(fields[SYSTEM_TIME]);
    }

    private Double peakMemory() throws IOException {
        List<String> lines = Files.readAllLines(process.resolve("status"));
        return lines.stream()
                .filter(line -> line.startsWith("VmHWM:"))
                .map(line -> Double.parseDouble(line.replaceAll("\\D", "")) / 1024)
                .findFirst()
                .orElse(peakMemoryMegabytes);
    }

    private static Double round(Double value) {
        return value == null ? null : Math.round(value * 10) / 10.0;
    }
}

package com.kronos.benchmark.worker.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.LoadTiming;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reads sample files in the format of Linux, because the tests also run on other systems. */
class ResourceSamplerTest {

    private static final long K6 = 42;

    @TempDir
    private Path proc;

    private LinuxCounters counters(long k6Ticks, long busy, long idle, long received, long resent) throws IOException {
        Path process = Files.createDirectories(proc.resolve("" + K6));
        Files.createDirectories(proc.resolve("net"));
        Files.writeString(process.resolve("stat"),
                "42 (k6 (run) x) S 1 2 3 4 5 6 7 8 9 10 " + (k6Ticks - 50) + " 50 0 0 20 0 12 0 99\n");
        Files.writeString(process.resolve("status"), "Name:\tk6\nVmHWM:\t  409600 kB\nVmRSS:\t  204800 kB\n");
        Files.writeString(proc.resolve("stat"), "cpu  " + busy + " 0 0 " + idle + " 0 0 0 0 7 7\ncpu0 1 2 3\n");
        Files.writeString(proc.resolve("meminfo"), "MemTotal:  1000 kB\nMemFree: 10 kB\nMemAvailable:  750 kB\n");
        Files.writeString(proc.resolve("net/dev"), """
                Inter-|   Receive                                                |  Transmit
                 face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs
                    lo: 999999 1 0 0 0 0 0 0 999999 1 0
                  eth0: %d 10 0 0 0 0 0 0 7000 10 0
                """.formatted(received));
        Files.writeString(proc.resolve("net/snmp"), """
                Ip: Forwarding DefaultTTL
                Ip: 1 64
                Tcp: RtoAlgorithm ActiveOpens AttemptFails CurrEstab InSegs OutSegs RetransSegs
                Tcp: 1 500 3 250 9000 8000 %d
                """.formatted(resent));
        return LinuxCounters.read(proc, K6);
    }

    @Test
    @DisplayName("one sample compares two moments: shares in percent, traffic as a difference, connections as they are")
    void between() throws IOException {
        LinuxCounters before = counters(1_000, 5_000, 5_000, 10_000, 20);
        LinuxCounters now = counters(1_400, 5_600, 5_200, 60_000, 25);

        GeneratorSample sample = ResourceSampler.between(before, now, 1, 8, 77);

        // k6 used 400 ticks of 800 possible ones; the computer was busy for 600 of 800 ticks.
        assertThat(sample).isEqualTo(new GeneratorSample(77, 75.0, 25.0, 50.0, 200.0, 50_000L, 0L, 5L, 0L, 250L));
        assertThat(now.k6PeakMegabytes()).isEqualTo(400.0);
    }

    @Test
    @DisplayName("a counter that started again gives no value instead of a negative one")
    void restartedCounters() throws IOException {
        GeneratorSample sample = ResourceSampler.between(
                counters(1_400, 5_600, 5_000, 60_000, 25), counters(1_000, 5_000, 5_800, 10_000, 20), 1, 8, 77);

        assertThat(sample).isEqualTo(new GeneratorSample(77, null, 25.0, null, 200.0, null, 0L, null, 0L, 250L));
    }

    @Test
    @DisplayName("a computer without these files gives no values instead of zeros")
    void missingFiles() throws IOException {
        counters(1_000, 1, 1, 1, 1);
        for (String file : List.of("stat", "meminfo", "net/dev", "net/snmp")) {
            Files.delete(proc.resolve(file));
        }
        LinuxCounters counters = LinuxCounters.read(proc, K6);

        assertThat(ResourceSampler.between(counters, counters, 1, 8, 77))
                .isEqualTo(new GeneratorSample(77, null, null, 0.0, 200.0, null, null, null, null, null));
        assertThatThrownBy(() -> LinuxCounters.read(proc, K6 + 1)).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("the time between the last full second and the end of k6 is recorded too: a race happens there")
    void endOfK6() throws Exception {
        counters(1_000, 5_000, 5_000, 10_000, 20);
        Path self = Files.createDirectories(proc.resolve("self"));
        Files.writeString(self.resolve("stat"), "7 (java) S 1 2 3 4 5 6 7 8 9 10 1 1 300 200 20 0 12 0 99\n");
        ResourceSampler sampler = new ResourceSampler(proc, K6);
        Thread.sleep(400);
        counters(1_000, 5_600, 5_200, 60_000, 25);
        Files.delete(proc.resolve(K6 + "/stat"));
        Files.writeString(self.resolve("stat"), "7 (java) S 1 2 3 4 5 6 7 8 9 10 1 1 1200 620 20 0 12 0 99\n");
        sampler.close();

        GeneratorSample end = sampler.samples().getLast();
        assertThat(sampler.samples()).hasSize(1);
        assertThat(end.receivedBytes()).isEqualTo(50_000);
        assertThat(end.retransmittedSegments()).isEqualTo(5);
        assertThat(end.machineCpuPercent()).isEqualTo(75.0);
        assertThat(end.k6CpuPercent()).isPositive();
        assertThat(end.k6MemoryMegabytes()).isNull();
    }

    @Test
    @DisplayName("a rest of a few milliseconds has traffic, but no share of the processors, which would be rounding")
    void shortRest() throws IOException {
        GeneratorSample sample = ResourceSampler.between(
                counters(1_000, 5_000, 5_000, 10_000, 20), counters(1_001, 5_001, 5_000, 60_000, 20), 0.005, 8, 77);

        assertThat(sample.receivedBytes()).isEqualTo(50_000);
        assertThat(sample.k6CpuPercent()).isNull();
        assertThat(sample.machineCpuPercent()).isNull();
    }

    @Test
    @DisplayName("an average covers the measured part alone, and is missing when nothing was sampled there")
    void average() {
        List<GeneratorSample> samples = List.of(cpu(1_000, 90.0), cpu(2_000, 10.0), cpu(3_000, null), cpu(4_000, 20.0),
                cpu(5_000, 90.0));

        assertThat(ResourceSampler.average(samples, measured(2_000L, 4_000L), GeneratorSample::k6CpuPercent))
                .isEqualTo(15.0);
        assertThat(ResourceSampler.average(samples, measured(2_100L, 2_900L), GeneratorSample::k6CpuPercent)).isNull();
        assertThat(ResourceSampler.average(samples, measured(null, null), GeneratorSample::k6CpuPercent)).isNull();
    }

    private static GeneratorSample cpu(long at, Double percent) {
        return new GeneratorSample(at, null, null, percent, null, null, null, null, null, null);
    }

    private static LoadTiming measured(Long from, Long to) {
        return new LoadTiming(Instant.EPOCH, from == null ? null : Instant.ofEpochMilli(from),
                to == null ? null : Instant.ofEpochMilli(to), Instant.ofEpochMilli(9_000));
    }
}

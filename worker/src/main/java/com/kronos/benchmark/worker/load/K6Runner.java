package com.kronos.benchmark.worker.load;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.GeneratorSamples;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.lock.LoadLock;
import com.kronos.benchmark.worker.run.Cancellation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs k6 and reads what it recorded. Call it from a thread that lives until k6 has ended: Linux ends k6 as soon as the
 * thread that started it is gone.
 */
public final class K6Runner {

    private static final Logger LOG = LoggerFactory.getLogger(K6Runner.class);
    private static final Duration STOP_TIME = Duration.ofSeconds(10);

    private final Path scripts;
    private final LoadLock loadLock;
    private final Cancellation cancellation;

    public K6Runner(Path scripts, LoadLock loadLock, Cancellation cancellation) {
        this.scripts = scripts;
        this.loadLock = loadLock;
        this.cancellation = cancellation;
    }

    /**
     * Sends the prepared load.
     *
     * @param runtimeDirectory protected folder with the plan
     * @param evidence         folder for records and totals, without credentials
     * @param longest          k6 is stopped after this time
     */
    public LoadResult run(Workload workload, Path runtimeDirectory, Path evidence, Duration longest) {
        Path records = evidence.resolve("records.txt");
        Path summary = evidence.resolve("summary.json");
        ProcessBuilder builder = new ProcessBuilder(loadLock.protect(List.of(
                "k6", "run", "--quiet", "--no-color", "--log-format", "raw", "--console-output", records.toString(),
                scripts.resolve(workload.isRace() ? "race.js" : "sustained.js").toString())));
        Map<String, String> variables = builder.environment();
        String path = variables.get("PATH");
        // k6 gets nothing from our environment, which may hold the management key.
        variables.clear();
        variables.put("PATH", path);
        variables.put("HOME", runtimeDirectory.toString());
        variables.put("K6_NO_USAGE_REPORT", "true");
        variables.put("KRONOS_EXECUTION_DIR", runtimeDirectory.toString());
        variables.put("KRONOS_SUMMARY_FILE", summary.toString());
        // k6's own messages may contain request addresses, so they stay in protected memory.
        builder.redirectErrorStream(true).redirectOutput(runtimeDirectory.resolve("k6.log").toFile());

        Instant loadStartedAt = now();
        Process process = start(builder);
        int exitCode;
        ResourceSampler sampler = new ResourceSampler(process.pid());
        try (sampler) {
            exitCode = waitFor(process, longest);
        }
        Instant loadEndedAt = now();
        LOG.info("k6 ended with exit code {}", exitCode);
        RecordReader.Content content = RecordReader.read(records);
        boolean complete = exitCode == 0 && Files.exists(summary);
        Long measuredStart =
                workload.isRace() ? content.measuredStartMillis() : arrivalStart(workload, content.records());
        K6Summary totals = complete ? JsonFiles.read(summary, K6Summary.class) : null;
        LoadTiming timing = timing(workload, loadStartedAt, measuredStart, content.records(), loadEndedAt);
        JsonFiles.write(evidence.resolve(GeneratorSamples.FILE), new GeneratorSamples(sampler.samples()));
        return new LoadResult(measuredStart, content.records(), content.unreadableLines(), totals,
                sampler.usage(exitCode, timing, totals, TransportError.count(content.records())), timing);
    }

    /** A race is measured until its last answer, a constant load for its planned time. */
    static LoadTiming timing(Workload workload, Instant loadStartedAt, Long measuredStart,
            List<OperationRecord> records, Instant loadEndedAt) {
        if (measuredStart == null) {
            return new LoadTiming(loadStartedAt, null, null, loadEndedAt);
        }
        long end = workload.isRace()
                ? records.stream().mapToLong(OperationRecord::endedMillis).max().orElse(measuredStart)
                : measuredStart + workload.durationSeconds() * 1_000L;
        return new LoadTiming(loadStartedAt, Instant.ofEpochMilli(measuredStart),
                Instant.ofEpochMilli(Math.max(measuredStart, end)), loadEndedAt);
    }

    private static Instant now() {
        return Instant.ofEpochMilli(System.currentTimeMillis());
    }

    /**
     * When the measured part of a constant load began. k6 starts its arrival clock only after it has activated all
     * virtual users, which takes about 0.1 s for 4,000 of them, and it does not report that moment. The warm-up shows
     * it: operation i starts i + 1 intervals after the clock. The least delayed operation is the most exact one.
     *
     * @return null when nothing was sent
     */
    static Long arrivalStart(Workload workload, List<OperationRecord> records) {
        double interval = 1_000.0 / workload.warmUpRatePerSecond();
        OptionalDouble clock = records.stream()
                .filter(record -> record.index() >= 0 && record.index() < workload.warmUpOperations())
                .mapToDouble(record -> record.sentMillis() - (record.index() + 1) * interval)
                .min();
        // One millisecond earlier, because send times are cut to whole milliseconds.
        return clock.isEmpty() ? null : (long) Math.floor(clock.getAsDouble()) + workload.warmUpSeconds() * 1_000L - 1;
    }

    private static Process start(ProcessBuilder builder) {
        try {
            return builder.start();
        } catch (IOException e) {
            throw new KronosException("k6 cannot be started. Run the worker in its container image", e);
        }
    }

    private int waitFor(Process process, Duration longest) {
        long end = System.nanoTime() + longest.toNanos();
        try {
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                if (cancellation.isRequested()) {
                    LOG.info("Stopping k6");
                    return stop(process);
                }
                if (System.nanoTime() > end) {
                    LOG.error("k6 did not end within {} s and is stopped", longest.toSeconds());
                    return stop(process);
                }
            }
            return process.exitValue();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new KronosException("Interrupted while k6 was running", e);
        }
    }

    private static int stop(Process process) throws InterruptedException {
        process.destroy();
        if (!process.waitFor(STOP_TIME.toSeconds(), TimeUnit.SECONDS)) {
            process.destroyForcibly();
        }
        return process.waitFor();
    }
}

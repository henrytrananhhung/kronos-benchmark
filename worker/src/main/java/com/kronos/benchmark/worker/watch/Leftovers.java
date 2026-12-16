package com.kronos.benchmark.worker.watch;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.BusyException;
import com.kronos.benchmark.worker.run.Maintenance;
import com.kronos.benchmark.worker.state.OpenBatch;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Recovers on its own what a dead worker left behind, as far as the saved management keys allow it. */
final class Leftovers {

    private static final Logger LOG = LoggerFactory.getLogger(Leftovers.class);
    private static final Duration INTERVAL = Duration.ofSeconds(30);

    private final WorkerEnvironment environment;
    private Instant next = Instant.MIN;
    private String reported = "";

    Leftovers(WorkerEnvironment environment) {
        this.environment = environment;
    }

    void completeRuns() {
        try {
            new Maintenance(environment, null).completeRuns();
        } catch (BusyException e) {
            LOG.debug("Another worker is running");
        } catch (KronosException e) {
            LOG.warn("Unfinished runs stay as they are. {}", e.getMessage());
        }
    }

    /** Looks at the markers without a lock. Only the recovery itself takes the locks, so it cannot disturb a run. */
    void recoverIfNeeded() {
        Map<String, OpenBatch> open = openBatches();
        if (open.isEmpty() || Instant.now().isBefore(next)) {
            return;
        }
        next = Instant.now().plus(INTERVAL);
        open.forEach(this::recover);
    }

    private void recover(String applicationId, OpenBatch batch) {
        String baseUrl = batch.configuration().at("/application/baseUrl").asString();
        try {
            ManagementKey key = ManagementKey.stored(environment.secretsDirectory(), applicationId, baseUrl)
                    .orElseThrow(() -> new KronosException("There is no saved management key for " + baseUrl
                            + ". Enter it in the portal, or use the recover command"));
            new Maintenance(environment, key).recover(applicationId);
        } catch (BusyException e) {
            LOG.debug("Another worker is running");
        } catch (KronosException e) {
            String problem = applicationId + " stays blocked. " + e.getMessage();
            if (!problem.equals(reported)) {
                LOG.warn("{}", problem);
                reported = problem;
            }
        }
    }

    /** One open batch of every application. */
    private Map<String, OpenBatch> openBatches() {
        Path folder = environment.data().openBatches();
        if (!Files.isDirectory(folder)) {
            return Map.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            List<Path> markers = files.filter(file -> file.toString().endsWith(".json")).toList();
            Map<String, OpenBatch> result = new TreeMap<>();
            for (Path marker : markers) {
                if (Files.exists(marker)) {
                    OpenBatch batch = JsonFiles.read(marker, OpenBatch.class);
                    result.put(batch.applicationId(), batch);
                }
            }
            return result;
        } catch (IOException e) {
            throw new KronosException("Cannot read " + folder, e);
        }
    }
}

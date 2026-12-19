package com.kronos.benchmark.worker.state;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.lock.WorkerLock;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

/** Shared files that describe what is running and what still needs cleanup. Only the owner of the lock may change them. */
public final class StateStore {

    private final Path activeRun;
    private final Path openBatches;
    private final WorkerLock lock;
    private final String ownerId;

    public StateStore(Path stateDirectory, WorkerLock lock, String ownerId) {
        this.activeRun = stateDirectory.resolve("active-run.json");
        this.openBatches = stateDirectory.resolve("open-batches");
        this.lock = lock;
        this.ownerId = ownerId;
    }

    /** Announces this run. A file left by a dead worker is replaced: holding the lock proves that it is dead. */
    public void begin(ActiveRun run) {
        requireLock();
        JsonFiles.write(activeRun, run);
    }

    public void end() {
        requireOwner();
        delete(activeRun);
    }

    /**
     * Removes the description of a dead worker's run, unless one of its batches still needs recovery. A kept batch
     * needs none: it waits for a person.
     */
    public void forgetDeadRun() {
        requireLock();
        if (Files.exists(activeRun)) {
            String runId = JsonFiles.read(activeRun, ActiveRun.class).runId();
            if (openBatches().stream().noneMatch(batch -> batch.runId().equals(runId) && !batch.retained())) {
                delete(activeRun);
            }
        }
    }

    public void open(OpenBatch batch) {
        requireOwner();
        JsonFiles.write(file(batch.batchId()), batch);
    }

    /** Keeps the test data of a batch until a person asks for its cleanup. The automatic recovery leaves it alone. */
    public void retain(String batchId) {
        requireOwner();
        JsonFiles.write(file(batchId), JsonFiles.read(file(batchId), OpenBatch.class).kept());
    }

    /** Remembers why a cleanup failed, for the people who have to correct it. The batch stays open. */
    public void failed(String batchId, String problem, Instant at) {
        requireLock();
        if (Files.exists(file(batchId))) {
            JsonFiles.write(file(batchId), JsonFiles.read(file(batchId), OpenBatch.class).failed(problem, at));
        }
    }

    /** Call this only after the application has confirmed that the batch is gone. */
    public void close(String batchId) {
        requireLock();
        delete(file(batchId));
    }

    public List<OpenBatch> openBatches() {
        if (!Files.isDirectory(openBatches)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(openBatches)) {
            return files.filter(file -> file.toString().endsWith(".json"))
                    .sorted()
                    .map(file -> JsonFiles.read(file, OpenBatch.class))
                    .toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + openBatches, e);
        }
    }

    private Path file(String batchId) {
        return openBatches.resolve(batchId + ".json");
    }

    private void requireLock() {
        if (!lock.isHeld()) {
            throw new KronosException("This worker lost its lock, so it must not change shared files");
        }
    }

    private void requireOwner() {
        requireLock();
        if (!Files.exists(activeRun) || !JsonFiles.read(activeRun, ActiveRun.class).ownerId().equals(ownerId)) {
            throw new KronosException("Another worker has taken over, so this one must not change shared files");
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + file, e);
        }
    }
}

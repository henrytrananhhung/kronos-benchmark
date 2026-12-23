package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.GeneratorSamples;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.model.BatchMarker;
import com.kronos.benchmark.portal.model.RunOwnership;
import com.kronos.benchmark.portal.model.RunRecord;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;

/** Runs as files: requests that the portal writes, and everything that the worker writes. */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class RunRepository {

    private final DataLayout data;

    public void request(RunRequest request) {
        JsonFiles.write(data.request(request.runId()), request);
    }

    public void requestCancel(String runId) {
        try {
            Files.createDirectories(data.requests());
            Files.createFile(data.cancelRequest(runId));
        } catch (FileAlreadyExistsException e) {
            // Asking twice changes nothing.
        } catch (IOException e) {
            throw new KronosException("Cannot write the cancel request of " + runId, e);
        }
    }

    /** Whether an administrator has paused new starts and cleanups for an update. */
    public boolean isPaused() {
        return Files.exists(data.maintenance());
    }

    public boolean isCancelRequested(String runId) {
        return Files.exists(data.cancelRequest(runId));
    }

    /** Asks the worker to remove the kept test data of a run. Asking twice is the same file, so it changes nothing. */
    public void requestCleanup(String runId) {
        try {
            Files.createDirectories(data.requests());
            Files.createFile(data.cleanupRequest(runId));
        } catch (FileAlreadyExistsException e) {
            // Asking twice changes nothing.
        } catch (IOException e) {
            throw new KronosException("Cannot write the cleanup request of " + runId, e);
        }
    }

    public boolean isCleanupRequested(String runId) {
        return Files.exists(data.cleanupRequest(runId));
    }

    /** All runs, newest first. */
    public List<RunRecord> findAll() {
        return Stream.concat(names(data.requests()).map(name -> name.replaceFirst("\\.json$", "")), names(data.runs()))
                .distinct()
                .sorted(Comparator.reverseOrder())
                .map(this::find)
                .flatMap(Optional::stream)
                .toList();
    }

    public boolean hasRequests() {
        return names(data.requests()).anyMatch(name -> name.endsWith(".json"));
    }

    /** Finds a run by its request, or by the folder that the worker has created for it. */
    public Optional<RunRecord> find(String runId) {
        if (!RunIds.isValid(runId)) {
            return Optional.empty();
        }
        RunOwnership ownership = ownership(runId);
        if (ownership.deletedAt() != null) {
            return Optional.empty();
        }
        // Order matters: the worker deletes a request only after it has written the status.
        boolean queued = Files.exists(data.request(runId));
        Optional<JsonNode> source = read(data.runSpec(runId), JsonNode.class)
                .or(() -> read(data.request(runId), JsonNode.class));
        Optional<RunStatus> status = read(data.status(runId), RunStatus.class);
        if (source.isEmpty() && status.isEmpty()) {
            return Optional.empty();
        }
        JsonNode configuration = source.map(node -> node.path("configuration")).orElse(null);
        JsonNode application = configuration == null ? null : configuration.path("application");
        JsonNode settlement = source.map(node -> node.at("/limits/settlementTimeoutSeconds")).orElse(null);
        return Optional.of(new RunRecord(runId,
                application == null ? null : application.path("id").asString(),
                application == null ? null : application.path("name").asString(),
                source.map(node -> Preset.of(node.path("preset").asString())).orElse(null),
                source.map(RunRepository::time).orElseGet(() -> RunIds.time(runId)),
                queued, status.orElse(null), configuration,
                source.map(node -> node.path("workloads")).orElse(null),
                application == null || !application.path("baseUrl").isString() ? null
                        : application.path("baseUrl").asString(),
                settlement != null && settlement.isInt() ? settlement.asInt() : null,
                ownership));
    }

    private static Instant time(JsonNode source) {
        return Instant.parse(source.path(source.has("requestedAt") ? "requestedAt" : "createdAt").asString());
    }

    private RunOwnership ownership(String runId) {
        return read(data.runOwnership(runId), RunOwnership.class).orElse(RunOwnership.NONE);
    }

    /** One after another, because two writers would share one temporary file. */
    public synchronized void saveOwnership(String runId, RunOwnership ownership) {
        JsonFiles.write(data.runOwnership(runId), ownership);
    }

    /** How many runs the person has started since then. Deleted reports count too. */
    public long countStartedBy(String email, Instant since) {
        return names(data.runOwnerships())
                .filter(name -> name.endsWith(".json"))
                .map(name -> read(data.runOwnerships().resolve(name), RunOwnership.class))
                .flatMap(Optional::stream)
                .filter(run -> email.equals(run.startedBy()) && run.startedAt().isAfter(since))
                .count();
    }

    /**
     * Deletes the report and the evidence of a run. It is marked first: from then on the run does not exist for the
     * portal, also when the rest of the deletion is interrupted.
     */
    public void delete(String runId, RunOwnership deleted) {
        saveOwnership(runId, deleted);
        deleteFolder(runId);
    }

    /** Completes deletions that were interrupted, for example because the portal was stopped. */
    @EventListener(ApplicationReadyEvent.class)
    public void finishDeletions() {
        names(data.runs())
                .filter(RunIds::isValid)
                .filter(runId -> ownership(runId).deletedAt() != null)
                .forEach(this::deleteFolder);
    }

    private void deleteFolder(String runId) {
        Path folder = data.run(runId);
        if (!Files.isDirectory(folder)) {
            return;
        }
        // Does not follow links, so nothing outside the folder is touched.
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + folder, e);
        }
    }

    public Optional<Path> result(String runId) {
        return RunIds.isValid(runId) && Files.isRegularFile(data.result(runId))
                ? Optional.of(data.result(runId)) : Optional.empty();
    }

    /** The load generator per second, in the order of time. Empty for older runs. */
    public List<GeneratorSample> generatorSamples(String runId, String executionId) {
        return read(data.generatorSamples(runId, executionId), GeneratorSamples.class).map(GeneratorSamples::samples)
                .orElse(List.of());
    }

    /** The folder with all files of a run. None of them contains credentials. */
    public Path folder(String runId) {
        return data.run(runId);
    }

    public Optional<Heartbeat> heartbeat() {
        return read(data.heartbeat(), Heartbeat.class);
    }

    /** The run that a worker has announced, also one of the command line. */
    public Optional<String> activeRun() {
        return read(data.activeRun(), JsonNode.class).map(node -> node.path("runId").asString());
    }

    /** Whether test data of this application may still exist, also that of the active run. */
    public boolean hasOpenBatch(String applicationId) {
        return openBatches().stream().anyMatch(batch -> batch.applicationId().equals(applicationId));
    }

    /** Every batch whose test data may still exist, the oldest first. */
    public List<BatchMarker> openBatches() {
        return names(data.openBatches())
                .filter(name -> name.endsWith(".json"))
                .sorted()
                .map(name -> read(data.openBatches().resolve(name), JsonNode.class))
                .flatMap(Optional::stream)
                .map(RunRepository::marker)
                .toList();
    }

    private static BatchMarker marker(JsonNode node) {
        JsonNode problemAt = node.path("problemAt");
        return new BatchMarker(node.path("batchId").asString(), node.path("runId").asString(),
                node.path("applicationId").asString(), node.at("/configuration/application/baseUrl").asString(""),
                node.path("retained").asBoolean(false),
                node.path("problem").isString() ? node.path("problem").asString() : null,
                problemAt.isString() ? Instant.parse(problemAt.asString()) : null);
    }

    /** The worker replaces and deletes files at any time, so a missing one is normal. */
    private static <T> Optional<T> read(Path file, Class<T> type) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(JsonFiles.read(file, type));
        } catch (KronosException e) {
            if (Files.exists(file)) {
                throw e;
            }
            return Optional.empty();
        }
    }

    private static Stream<String> names(Path directory) {
        if (!Files.isDirectory(directory)) {
            return Stream.empty();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).toList().stream();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + directory, e);
        }
    }
}

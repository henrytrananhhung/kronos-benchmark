package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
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
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;

/** Runs as files: requests that the portal writes, and everything that the worker writes. */
@Repository
public class RunRepository {

    private final DataLayout data;

    RunRepository(DataLayout data) {
        this.data = data;
    }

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

    public boolean isCancelRequested(String runId) {
        return Files.exists(data.cancelRequest(runId));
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
        return Optional.of(new RunRecord(runId,
                application == null ? null : application.path("id").asString(),
                application == null ? null : application.path("name").asString(),
                source.map(node -> Preset.of(node.path("preset").asString())).orElse(null),
                source.map(RunRepository::time).orElseGet(() -> RunIds.time(runId)),
                queued, status.orElse(null), configuration,
                source.map(node -> node.path("workloads")).orElse(null)));
    }

    private static Instant time(JsonNode source) {
        return Instant.parse(source.path(source.has("requestedAt") ? "requestedAt" : "createdAt").asString());
    }

    public Optional<Path> result(String runId) {
        return RunIds.isValid(runId) && Files.isRegularFile(data.result(runId))
                ? Optional.of(data.result(runId)) : Optional.empty();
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

    /** Applications with test data that was not removed yet, except for the batch of the active run. */
    public List<String> blockedApplications() {
        String active = activeRun().orElse("");
        return openBatches()
                .filter(batch -> !batch.path("runId").asString().equals(active))
                .map(batch -> batch.path("applicationId").asString())
                .distinct()
                .toList();
    }

    /** Whether test data of this application may still exist, also that of the active run. */
    public boolean hasOpenBatch(String applicationId) {
        return openBatches().anyMatch(batch -> batch.path("applicationId").asString().equals(applicationId));
    }

    private Stream<JsonNode> openBatches() {
        return names(data.openBatches())
                .filter(name -> name.endsWith(".json"))
                .map(name -> read(data.openBatches().resolve(name), JsonNode.class))
                .flatMap(Optional::stream);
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

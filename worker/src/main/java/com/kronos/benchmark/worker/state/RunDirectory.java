package com.kronos.benchmark.worker.state;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.RunResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** The files of one run. None of them may contain credentials. */
public final class RunDirectory {

    private final Path directory;

    public RunDirectory(Path runsDirectory, String runId) {
        this.directory = runsDirectory.resolve(runId);
    }

    /** The IDs of all runs, oldest first. */
    public static List<String> list(Path runsDirectory) {
        if (!Files.isDirectory(runsDirectory)) {
            return List.of();
        }
        try (Stream<Path> folders = Files.list(runsDirectory)) {
            return folders.filter(Files::isDirectory).map(folder -> folder.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + runsDirectory, e);
        }
    }

    public void writeSpec(RunSpec spec) {
        JsonFiles.write(directory.resolve("run-spec.json"), spec);
    }

    public RunSpec readSpec() {
        return JsonFiles.read(directory.resolve("run-spec.json"), RunSpec.class);
    }

    public void writeStatus(RunStatus status) {
        JsonFiles.write(directory.resolve("status.json"), status);
    }

    public void writeResult(RunResult result) {
        JsonFiles.write(resultFile(), result);
    }

    public RunResult readResult() {
        return JsonFiles.read(resultFile(), RunResult.class);
    }

    /** Saves the result of one execution, so that it survives the end of the worker. */
    public void writeExecution(ExecutionResult execution) {
        JsonFiles.write(executionFile(execution.workload().id()), execution);
    }

    public Optional<ExecutionResult> readExecution(String executionId) {
        Path file = executionFile(executionId);
        return Files.exists(file) ? Optional.of(JsonFiles.read(file, ExecutionResult.class)) : Optional.empty();
    }

    private Path executionFile(String executionId) {
        return directory.resolve("executions").resolve(executionId).resolve("execution.json");
    }

    /** Whether the result exists and the status says so. */
    public boolean isFinished() {
        Path status = directory.resolve("status.json");
        return hasResult() && Files.exists(status)
                && JsonFiles.read(status, RunStatus.class).state() == RunState.FINISHED;
    }

    public boolean hasSpec() {
        return Files.exists(directory.resolve("run-spec.json"));
    }

    public boolean hasResult() {
        return Files.exists(resultFile());
    }

    public Path resultFile() {
        return directory.resolve("result.json");
    }

    /** Folder for the evidence of one execution. */
    public Path execution(String executionId) {
        Path folder = directory.resolve("executions").resolve(executionId);
        try {
            return Files.createDirectories(folder);
        } catch (IOException e) {
            throw new KronosException("Cannot create " + folder, e);
        }
    }
}

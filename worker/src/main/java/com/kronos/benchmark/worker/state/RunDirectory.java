package com.kronos.benchmark.worker.state;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.RunStatus;
import com.kronos.benchmark.worker.result.RunResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The files of one run. None of them may contain credentials. */
public final class RunDirectory {

    private final Path directory;

    public RunDirectory(Path runsDirectory, String runId) {
        this.directory = runsDirectory.resolve(runId);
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

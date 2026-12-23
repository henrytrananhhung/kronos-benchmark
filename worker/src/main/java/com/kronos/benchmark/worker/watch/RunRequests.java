package com.kronos.benchmark.worker.watch;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.storage.DataLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** The folder in which the portal leaves its requests. A request disappears only after it has been dealt with. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class RunRequests {

    private static final String REQUEST = ".json";
    private static final String CLEANUP = ".cleanup";

    private final DataLayout data;

    /** ID of the oldest request. */
    Optional<String> next() {
        if (!Files.isDirectory(data.requests())) {
            return Optional.empty();
        }
        try (Stream<Path> files = Files.list(data.requests())) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(REQUEST))
                    .map(name -> name.substring(0, name.length() - REQUEST.length()))
                    .filter(RunIds::isValid)
                    .sorted()
                    .findFirst();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + data.requests(), e);
        }
    }

    /** The run of the oldest request to clean up kept test data. */
    Optional<String> nextCleanup() {
        if (!Files.isDirectory(data.requests())) {
            return Optional.empty();
        }
        try (Stream<Path> files = Files.list(data.requests())) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(CLEANUP))
                    .map(name -> name.substring(0, name.length() - CLEANUP.length()))
                    .filter(RunIds::isValid)
                    .sorted()
                    .findFirst();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + data.requests(), e);
        }
    }

    void cleanupDone(String runId) {
        try {
            Files.deleteIfExists(data.cleanupRequest(runId));
        } catch (IOException e) {
            throw new KronosException("Cannot delete the cleanup request of " + runId, e);
        }
    }

    boolean isCancelled(String runId) {
        return Files.exists(data.cancelRequest(runId));
    }

    /** The cancel file goes last, so that a crash in between cannot start a cancelled run. */
    void done(String runId) {
        try {
            Files.deleteIfExists(data.request(runId));
            Files.deleteIfExists(data.cancelRequest(runId));
        } catch (IOException e) {
            throw new KronosException("Cannot delete the request of " + runId, e);
        }
    }
}

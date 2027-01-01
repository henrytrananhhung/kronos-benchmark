package com.kronos.benchmark.portal.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.model.run.RunOwnership;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.io.TempDir;

class RunRepositoryTest {

    private static final String RUN = "20270101-100000-aaaaaa";

    @TempDir
    private Path directory;

    /** The VM as in kronosctl: it looks for the mark before each file and never creates a folder. */
    private void moveRawFiles(DataLayout data, CountDownLatch moving) {
        Path records = data.run(RUN).resolve("executions/race/records.txt");
        Path work = directory.resolve("records.new");
        while (!Files.exists(data.runOwnership(RUN))) {
            try {
                Files.writeString(work, "records");
                Files.move(work, records);
                Files.deleteIfExists(records);
            } catch (IOException e) {
                // The folder is gone, or Windows still holds a file that is being deleted.
            }
            moving.countDown();
        }
    }

    @RepeatedTest(20)
    @DisplayName("a report is deleted completely while the VM moves its raw files, and they do not bring it back")
    void deletionWhileFilesMove() throws InterruptedException {
        DataLayout data = new DataLayout(directory.resolve("data"));
        for (String execution : new String[] {"race", "sustained"}) {
            JsonFiles.writeText(data.run(RUN).resolve("executions").resolve(execution).resolve("execution.json"), "{}");
        }
        JsonFiles.writeText(data.result(RUN), "{}");
        CountDownLatch moving = new CountDownLatch(1);
        CompletableFuture<Void> vm = CompletableFuture.runAsync(() -> moveRawFiles(data, moving));
        moving.await();

        new RunRepository(data).delete(RUN, RunOwnership.NONE.deleted("admin@example.com", Instant.now()));
        vm.join();

        assertThat(data.run(RUN)).doesNotExist();
    }
}

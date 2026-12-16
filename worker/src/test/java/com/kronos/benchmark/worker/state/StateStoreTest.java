package com.kronos.benchmark.worker.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.exception.RefusedException;
import com.kronos.benchmark.worker.lock.WorkerLock;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StateStoreTest {

    @TempDir
    private Path directory;

    private static ActiveRun run(String owner) {
        // The deadline passed long ago. It must not matter.
        return new ActiveRun("run-" + owner, owner, "app", Instant.EPOCH, Instant.EPOCH);
    }

    private static OpenBatch batch(String id) {
        return new OpenBatch(id, "run-a", "app", Workload.race(1_000), Instant.EPOCH,
                JsonMappers.standard().createObjectNode());
    }

    @Test
    @DisplayName("a second worker is refused while the lock is held, even when the deadline has passed")
    void lock() {
        try (WorkerLock lock = WorkerLock.acquire(directory)) {
            new StateStore(directory, lock, "a").begin(run("a"));
            assertThatThrownBy(() -> WorkerLock.acquire(directory)).isInstanceOf(RefusedException.class)
                    .hasMessageContaining("Another worker is running");
            assertThat(lock.isHeld()).isTrue();
        }
        WorkerLock.acquire(directory).close();
    }

    @Test
    @DisplayName("a marker stays until it is closed")
    void markers() {
        try (WorkerLock lock = WorkerLock.acquire(directory)) {
            StateStore state = new StateStore(directory, lock, "a");
            assertThat(state.openBatches()).isEmpty();
            state.begin(run("a"));
            state.open(batch("run-a-race"));
            state.end();
            assertThat(state.openBatches()).containsExactly(batch("run-a-race"));
            state.close("run-a-race");
            assertThat(state.openBatches()).isEmpty();
        }
    }

    @Test
    @DisplayName("a dead run is forgotten only when none of its batches is open")
    void deadRun() {
        Path description = directory.resolve("active-run.json");
        try (WorkerLock lock = WorkerLock.acquire(directory)) {
            StateStore dead = new StateStore(directory, lock, "a");
            dead.begin(run("a"));
            dead.open(batch("run-a-race"));

            StateStore recovery = new StateStore(directory, lock, "b");
            recovery.forgetDeadRun();
            assertThat(description).exists();
            recovery.close("run-a-race");
            recovery.forgetDeadRun();
            assertThat(description).doesNotExist();
            recovery.forgetDeadRun();
        }
    }

    @Test
    @DisplayName("a worker without the lock, or one that was replaced, cannot change shared files")
    void staleWorker() {
        WorkerLock lock = WorkerLock.acquire(directory);
        StateStore old = new StateStore(directory, lock, "old");
        old.begin(run("old"));
        new StateStore(directory, lock, "new").begin(run("new"));

        assertThatThrownBy(() -> old.open(batch("run-a-race"))).isInstanceOf(KronosException.class)
                .hasMessageContaining("taken over");
        assertThatThrownBy(old::end).isInstanceOf(KronosException.class);
        lock.close();
        assertThatThrownBy(() -> old.close("run-a-race")).isInstanceOf(KronosException.class)
                .hasMessageContaining("lost its lock");
        assertThatThrownBy(() -> old.begin(run("old"))).isInstanceOf(KronosException.class);
    }
}

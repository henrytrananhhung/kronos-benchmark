package com.kronos.benchmark.worker.lock;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.worker.exception.BusyException;
import com.kronos.benchmark.worker.exception.RefusedException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The lock that k6 itself holds for its whole life. While any k6 is alive, even one whose worker has died, no run and
 * no recovery can start.
 *
 * <p>It uses the Linux tool {@code flock}, because Java's own file locks are a different kind: the two do not see each
 * other, and Java's kind does not survive the start of another program.
 */
public final class LoadLock {

    private static final int HELD = 1;

    private final Path file;

    public LoadLock(Path stateDirectory) {
        this.file = stateDirectory.resolve("load.lock");
    }

    /** Refuses when k6 still runs, or when the tools that protect against an orphaned k6 are missing. */
    public void requireFree() {
        if (run("setpriv", "--version") != 0) {
            throw new RefusedException("setpriv does not work here. Run the worker in its container image");
        }
        if (!isFree()) {
            throw new BusyException("k6 of an earlier run is still alive. Stop its container first");
        }
    }

    public boolean isFree() {
        int exitCode = run("flock", "--nonblock", file.toString(), "true");
        if (exitCode != 0 && exitCode != HELD) {
            throw new RefusedException("This file system cannot provide the load lock, so nothing was started");
        }
        return exitCode == 0;
    }

    /**
     * Wraps a command so that the started program holds the lock and Linux ends it together with its parent thread.
     * {@code flock} and {@code setpriv} replace themselves, so the process ID is the one of the program.
     */
    public List<String> protect(List<String> command) {
        List<String> all = new ArrayList<>(List.of(
                "flock", "--nonblock", "--no-fork", file.toString(), "setpriv", "--pdeathsig", "KILL"));
        all.addAll(command);
        return all;
    }

    private static int run(String... command) {
        try {
            return new ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                    .waitFor();
        } catch (IOException e) {
            throw new RefusedException(command[0] + " is missing. Run the worker in its container image");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KronosException("Interrupted while checking the load lock", e);
        }
    }
}

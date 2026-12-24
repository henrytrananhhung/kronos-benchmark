package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.worker.model.Cancellation;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Turns Ctrl+C or a stopped container into a clean end: the program may finish only after k6 is stopped, the test data
 * is removed and the result is written.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class ShutdownGuard implements AutoCloseable {

    /** Shorter than stop_grace_period in compose.yaml, after which Docker kills the container. */
    private static final long LONGEST_SECONDS = 55;

    private final CountDownLatch finished = new CountDownLatch(1);
    private final Cancellation cancellation;
    private volatile int exitCode = ExitCode.REFUSED;

    static ShutdownGuard install(Cancellation cancellation) {
        ShutdownGuard guard = new ShutdownGuard(cancellation);
        Runtime.getRuntime().addShutdownHook(new Thread(guard::shutDown, "shutdown"));
        return guard;
    }

    int exitWith(int code) {
        exitCode = code;
        return code;
    }

    @Override
    public void close() {
        finished.countDown();
    }

    private void shutDown() {
        if (finished.getCount() == 0) {
            return;
        }
        LOG.warn("Stopping. The test data is removed first");
        cancellation.request();
        try {
            if (finished.await(LONGEST_SECONDS, TimeUnit.SECONDS)) {
                // Without this, the exit code would only say that a signal arrived.
                Runtime.getRuntime().halt(exitCode);
            }
            LOG.error("The cleanup did not finish in time. The next run or the recover command repeats it");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

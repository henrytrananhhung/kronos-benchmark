package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.worker.exception.CancelledException;
import java.time.Duration;

/** Tells the running steps that the operator wants to stop. Cleanup ignores it on purpose. */
public final class Cancellation {

    private boolean requested;

    public synchronized void request() {
        requested = true;
        notifyAll();
    }

    public synchronized boolean isRequested() {
        return requested;
    }

    public void check() {
        if (isRequested()) {
            throw new CancelledException();
        }
    }

    /** Waits, but ends at once with an exception when the run is cancelled. */
    public synchronized void pause(Duration duration) {
        long end = System.nanoTime() + duration.toNanos();
        long left = duration.toMillis();
        while (!requested && left > 0) {
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancelledException();
            }
            left = Duration.ofNanos(end - System.nanoTime()).toMillis();
        }
        check();
    }
}

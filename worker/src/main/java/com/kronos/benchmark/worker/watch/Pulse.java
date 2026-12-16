package com.kronos.benchmark.worker.watch;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.run.Cancellation;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Small side thread: shows that the worker is alive, and passes cancel requests on to the running benchmark. */
final class Pulse implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Pulse.class);
    private static final Duration STEP = Duration.ofMillis(500);

    private record Work(String runId, Cancellation cancellation) {
    }

    private final DataLayout data;
    private final RunRequests requests;
    private final Cancellation stop;
    private final Thread thread;
    private volatile Work work;
    private volatile boolean closed;

    Pulse(DataLayout data, RunRequests requests, Cancellation stop) {
        this.data = data;
        this.requests = requests;
        this.stop = stop;
        this.thread = Thread.ofPlatform().daemon().name("pulse").start(this::beat);
    }

    void working(String runId, Cancellation cancellation) {
        work = new Work(runId, cancellation);
    }

    void idle() {
        work = null;
    }

    @Override
    public void close() {
        closed = true;
        thread.interrupt();
    }

    private void beat() {
        Instant next = Instant.MIN;
        String shown = null;
        while (!closed) {
            try {
                Work current = work;
                if (current != null && (stop.isRequested() || requests.isCancelled(current.runId()))) {
                    current.cancellation().request();
                }
                String runId = current == null ? null : current.runId();
                Instant now = Instant.now();
                if (!now.isBefore(next) || !Objects.equals(runId, shown)) {
                    next = now.plus(Heartbeat.INTERVAL);
                    shown = runId;
                    JsonFiles.write(data.heartbeat(), new Heartbeat(now, runId));
                }
                Thread.sleep(STEP);
            } catch (KronosException e) {
                LOG.warn("No sign of life. {}", e.getMessage());
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}

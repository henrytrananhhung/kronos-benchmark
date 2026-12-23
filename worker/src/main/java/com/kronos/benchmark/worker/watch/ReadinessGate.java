package com.kronos.benchmark.worker.watch;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.Readiness;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.exception.CancelledException;
import com.kronos.benchmark.worker.run.Cancellation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Before an official run on Google Cloud touches the application: the monitor must have confirmed just now that it can
 * read everything the run needs, for the current token of the run's monitoring request (decision 108). Otherwise the run
 * is not started, so it never becomes an official benchmark without its evidence.
 */
final class ReadinessGate {

    /** The monitor answers every minute; an older answer says nothing about now. */
    static final Duration FRESH = Duration.ofMinutes(2);
    static final Duration LONGEST_WAIT = Duration.ofMinutes(3);
    private static final Duration STEP = Duration.ofSeconds(5);
    static final String CODE = "MONITORING_NOT_READY";

    private final DataLayout data;
    private final Clock clock;
    private final Duration longest;
    private final Duration step;

    ReadinessGate(DataLayout data) {
        this(data, Clock.systemUTC(), LONGEST_WAIT, STEP);
    }

    ReadinessGate(DataLayout data, Clock clock, Duration longest, Duration step) {
        this.data = data;
        this.clock = clock;
        this.longest = longest;
        this.step = step;
    }

    /**
     * Returns when the run may start.
     *
     * @throws KronosException     when the monitor has not confirmed it in time; nothing was sent then
     * @throws CancelledException  when the run or the worker is stopped while it waits
     */
    void await(String runId, Cancellation stop, BooleanSupplier cancelled) {
        Instant until = clock.instant().plus(longest);
        String why = "the monitor has not answered";
        while (true) {
            if (cancelled.getAsBoolean()) {
                throw new CancelledException();
            }
            Optional<String> problem = problem(runId);
            if (problem.isEmpty()) {
                return;
            }
            why = problem.get();
            if (!clock.instant().isBefore(until)) {
                throw new KronosException(CODE + ": infrastructure monitoring is not ready for this official run ("
                        + why + "). Nothing was sent to the application. Check the monitoring of the application, "
                        + "then start the run again");
            }
            stop.pause(step);
        }
    }

    /**
     * Between two executions of an official run: waits until the monitor has read every configuration after the load
     * that ended at {@code after}, so that the next execution has a reading before it and the one before a reading after
     * it (decision 108). It never stops the run, because monitoring never changes a verdict: after the longest wait the
     * run goes on, and the official record shows the gap.
     *
     * @return whether the reading came in time
     */
    boolean awaitConfiguration(String runId, Instant after, Cancellation stop) {
        Instant until = clock.instant().plus(longest);
        while (!stop.isRequested()) {
            if (readAfter(runId, after)) {
                return true;
            }
            if (!clock.instant().isBefore(until)) {
                return false;
            }
            try {
                stop.pause(step);
            } catch (CancelledException e) {
                return false;
            }
        }
        return false;
    }

    private boolean readAfter(String runId, Instant after) {
        Optional<MonitoringRequest> request = read(data.monitoringRequest(runId), MonitoringRequest.class);
        return request.isPresent() && read(data.monitoringReadiness(runId), Readiness.class)
                .filter(readiness -> readiness.runId().equals(runId)
                        && readiness.token().equals(request.get().token()))
                .filter(readiness -> !readiness.checkedAt().isBefore(after) && readiness.ready()).isPresent();
    }

    /** Why the run may not start now, or empty when it may. */
    private Optional<String> problem(String runId) {
        Optional<MonitoringRequest> request = read(data.monitoringRequest(runId), MonitoringRequest.class);
        if (request.isEmpty() || !request.get().evidenceRequired()) {
            return Optional.of("the portal has not asked the monitor for this run");
        }
        Optional<Readiness> readiness = read(data.monitoringReadiness(runId), Readiness.class);
        if (readiness.isEmpty() || !readiness.get().token().equals(request.get().token())
                || !readiness.get().runId().equals(runId)) {
            return Optional.of("the monitor has not answered");
        }
        if (readiness.get().checkedAt().plus(FRESH).isBefore(clock.instant())) {
            return Optional.of("the last answer of the monitor is older than " + FRESH.toMinutes() + " minutes");
        }
        if (!readiness.get().ready()) {
            return Optional.of(reasons(readiness.get()));
        }
        return Optional.empty();
    }

    /** Kinds and reasons only: names of resources do not belong into the status of a run. */
    private static String reasons(Readiness readiness) {
        List<String> reasons = new ArrayList<>();
        if (readiness.problem() != null) {
            reasons.add(readiness.problem());
        }
        for (AccessCheckResult.Entry entry : readiness.resources()) {
            if (!entry.readable()) {
                reasons.add(entry.resource().type().label() + ": "
                        + (entry.configuration() != null ? "configuration " + entry.configuration() : "")
                        + (entry.configuration() != null && entry.metrics() != null ? ", " : "")
                        + (entry.metrics() != null ? "measurements " + entry.metrics() : ""));
            }
        }
        return reasons.isEmpty() ? "not ready" : String.join("; ", reasons);
    }

    /** The portal and the monitor replace their files at any time, so a missing or half-read one is no answer yet. */
    private static <T> Optional<T> read(Path file, Class<T> type) {
        try {
            return Files.isRegularFile(file) ? Optional.of(JsonFiles.read(file, type)) : Optional.empty();
        } catch (KronosException e) {
            return Optional.empty();
        }
    }
}

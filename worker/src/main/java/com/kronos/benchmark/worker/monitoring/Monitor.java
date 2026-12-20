package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Collects measurements from Google Cloud after a run, apart from the benchmark: it sees only the requests of the portal,
 * and nothing waits for it. Whatever it has not done when it stops, it does after its next start.
 */
public final class Monitor {

    private static final Logger LOG = LoggerFactory.getLogger(Monitor.class);
    private static final Duration STEP = Duration.ofSeconds(5);
    private static final Duration BACKOFF = Duration.ofSeconds(2);
    private static final String JSON = ".json";

    private final DataLayout data;
    private final Clock clock;
    private final List<ResourceCollector> collectors;
    private final RunCollection collection;
    /** Tokens of requests that need nothing more, so that their results are not read in every step. */
    private final Map<String, String> finished = new HashMap<>();

    public Monitor(DataLayout data, GoogleAddresses addresses) {
        this(data, new GoogleClient(addresses, BACKOFF), Clock.systemUTC());
    }

    Monitor(DataLayout data, GoogleClient client, Clock clock) {
        this.data = data;
        this.clock = clock;
        this.collectors = List.of(new CloudRunCollector(client), new CloudSqlCollector(client),
                new KronosVmCollector(client));
        this.collection = new RunCollection(collectors);
    }

    /** Runs until the thread is interrupted or the program ends. Every file is complete at every moment. */
    public void watch() {
        LOG.info("Waiting for requests");
        try {
            while (!Thread.currentThread().isInterrupted()) {
                step();
                Thread.sleep(STEP);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void step() {
        signOfLife();
        for (String id : names(data.accessCheckRequests())) {
            safely(id, () -> check(id));
        }
        for (String runId : names(data.monitoringRequests())) {
            safely(runId, () -> collect(runId));
            signOfLife();
        }
        deleteWithoutRequest(data.monitoringResults(), data.monitoringRequests());
        deleteWithoutRequest(data.accessCheckResults(), data.accessCheckRequests());
    }

    private void signOfLife() {
        safely("heartbeat", () -> JsonFiles.write(data.monitorHeartbeat(), new Heartbeat(clock.instant(), null)));
    }

    /** One bad file or one failure must not stop the others. */
    private static void safely(String what, Runnable work) {
        try {
            work.run();
        } catch (KronosException e) {
            LOG.warn("{}: {}", what, e.getMessage());
        } catch (RuntimeException e) {
            // Messages of other libraries may quote an address with private names.
            LOG.error("{}: internal error {}", what, e.getClass().getName());
        }
    }

    private void collect(String runId) {
        Optional<MonitoringRequest> found = read(data.monitoringRequest(runId), MonitoringRequest.class);
        if (found.isEmpty() || !found.get().runId().equals(runId) || found.get().token().equals(finished.get(runId))) {
            return;
        }
        MonitoringRequest request = found.get();
        MonitoringResult result = read(data.monitoringResult(runId), MonitoringResult.class).orElse(null);
        Instant now = clock.instant();
        if (result == null || !result.token().equals(request.token())) {
            result = collection.begin(request, result, now);
            if (!store(request, result)) {
                return;
            }
        }
        if (!result.finished() && request.executions() != null) {
            result = request.executions().isEmpty() ? RunCollection.finished(result, now) : next(request, result, now);
            if (!store(request, result)) {
                return;
            }
        }
        if (result.finished()) {
            finished.put(runId, request.token());
        }
    }

    private MonitoringResult next(MonitoringRequest request, MonitoringResult result, Instant now) {
        if (result.nextAttemptAt() == null) {
            return collection.prepare(result, request, now);
        }
        if (result.nextAttemptAt().isAfter(now)) {
            return result;
        }
        MonitoringResult counted = RunCollection.counted(result, now);
        if (!store(request, counted)) {
            return counted;
        }
        MonitoringResult collected = collection.attempt(counted, request, now);
        LOG.info("{}: attempt {}, {}", request.runId(), collected.attempts(),
                collected.finished() ? "finished" : "something is still missing");
        return collected;
    }

    /**
     * Writes a result only while its request is there unchanged. The portal deletes the request before the result, so a
     * deleted report never gets one again: either the request is gone before the writing, or it is gone afterwards and
     * the result is deleted here.
     *
     * @return false when the work is out of date
     */
    private boolean store(MonitoringRequest request, MonitoringResult result) {
        if (!isCurrent(request)) {
            return false;
        }
        MonitoringResult stored = read(data.monitoringResult(request.runId()), MonitoringResult.class).orElse(null);
        if (!result.equals(stored)) {
            JsonFiles.write(data.monitoringResult(request.runId()), result);
        }
        if (Files.notExists(data.monitoringRequest(request.runId()))) {
            delete(data.monitoringResult(request.runId()));
            return false;
        }
        return true;
    }

    private boolean isCurrent(MonitoringRequest request) {
        return read(data.monitoringRequest(request.runId()), MonitoringRequest.class)
                .filter(now -> now.token().equals(request.token())).isPresent();
    }

    /** Answers whether the named resources can be read. The portal asks only for approved projects. */
    private void check(String id) {
        Optional<AccessCheckRequest> found = read(data.accessCheckRequest(id), AccessCheckRequest.class);
        boolean answered = read(data.accessCheckResult(id), AccessCheckResult.class)
                .filter(answer -> found.isPresent() && answer.token().equals(found.get().token())).isPresent();
        if (found.isEmpty() || answered || !found.get().target().problems().isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        String projectId = found.get().target().projectId();
        List<AccessCheckResult.Entry> entries = found.get().target().resources().stream()
                .map(resource -> entry(projectId, resource, now)).toList();
        JsonFiles.write(data.accessCheckResult(id), new AccessCheckResult(found.get().token(), now, entries));
    }

    private AccessCheckResult.Entry entry(String projectId, MonitoredResource resource, Instant now) {
        ResourceCollector collector =
                collectors.stream().filter(one -> one.type() == resource.type()).findFirst().orElseThrow();
        return new AccessCheckResult.Entry(resource,
                problem(() -> collector.configuration(projectId, resource, now)),
                problem(() -> collector.requireReadable(projectId, resource, now)));
    }

    private static MissingReason problem(Runnable read) {
        try {
            read.run();
            return null;
        } catch (GoogleException e) {
            return e.reason();
        }
    }

    /** A report that was deleted while the monitor was stopped. */
    private void deleteWithoutRequest(Path results, Path requests) {
        names(results).stream().filter(name -> Files.notExists(requests.resolve(name + JSON))).forEach(name -> {
            finished.remove(name);
            safely(name, () -> delete(results.resolve(name + JSON)));
        });
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + file, e);
        }
    }

    /** The portal replaces and deletes files at any time, so a missing one is normal. */
    private static <T> Optional<T> read(Path file, Class<T> type) {
        try {
            return Files.isRegularFile(file) ? Optional.of(JsonFiles.read(file, type)) : Optional.empty();
        } catch (KronosException e) {
            if (Files.exists(file)) {
                throw e;
            }
            return Optional.empty();
        }
    }

    private static List<String> names(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JSON))
                    .map(name -> name.substring(0, name.length() - JSON.length())).sorted().toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + directory, e);
        }
    }
}

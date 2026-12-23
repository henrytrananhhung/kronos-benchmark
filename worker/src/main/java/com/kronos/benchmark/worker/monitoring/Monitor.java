package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest.TargetState;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.Readiness;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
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
    /** How often the readiness of a waiting official run is checked again. The worker accepts an answer of 2 minutes. */
    static final Duration READINESS_EVERY = Duration.ofSeconds(60);

    private final DataLayout data;
    private final Clock clock;
    private final List<ResourceCollector> collectors;
    private final CloudRunCollector cloudRun;
    private final RunCollection collection;
    /** Tokens of requests that need nothing more, so that their results are not read in every step. */
    private final Map<String, String> finished = new HashMap<>();

    public Monitor(DataLayout data, GoogleAddresses addresses) {
        this(data, new GoogleClient(addresses, BACKOFF), Clock.systemUTC());
    }

    Monitor(DataLayout data, GoogleClient client, Clock clock) {
        this.data = data;
        this.clock = clock;
        this.cloudRun = new CloudRunCollector(client);
        this.collectors = List.of(cloudRun, new CloudSqlCollector(client), new RedisCollector(client),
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
            safely(runId, () -> ready(runId));
            safely(runId, () -> collect(runId));
            signOfLife();
        }
        deleteWithoutRequest(data.monitoringResults(), data.monitoringRequests());
        deleteWithoutRequest(data.monitoringReadiness(), data.monitoringRequests());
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

    /**
     * While an official run on Google Cloud waits for the worker: whether everything it needs can be read, the computer of
     * Kronos included. The worker starts the run only with a fresh answer for the current token (decision 108).
     */
    private void ready(String runId) {
        Optional<MonitoringRequest> found = read(data.monitoringRequest(runId), MonitoringRequest.class);
        if (found.isEmpty() || !found.get().evidenceRequired() || found.get().executions() != null
                || !found.get().runId().equals(runId)) {
            return;
        }
        MonitoringRequest request = found.get();
        Instant now = clock.instant();
        boolean fresh = read(data.monitoringReadiness(runId), Readiness.class)
                .filter(last -> last.token().equals(request.token()))
                .filter(last -> last.checkedAt().plus(READINESS_EVERY).isAfter(now)).isPresent();
        if (fresh) {
            return;
        }
        MonitoringTarget target = request.target();
        boolean included = request.targetState() == TargetState.INCLUDED && target != null
                && target.problems().isEmpty();
        List<Reading> readings = new ArrayList<>();
        if (included) {
            target.resources().forEach(resource -> readings.add(read(target.projectId(), resource, now)));
        }
        readings.add(read(null, new MonitoredResource(ResourceType.KRONOS_VM, null, null), now));
        List<AccessCheckResult.Entry> entries = readings.stream().map(Reading::entry).toList();
        boolean ready = included && entries.stream().allMatch(AccessCheckResult.Entry::readable);
        if (!isCurrent(request)) {
            return;
        }
        keep(request, readings);
        JsonFiles.write(data.monitoringReadiness(runId), new Readiness(runId, request.token(), now, ready, entries,
                included ? null : "The project of the application is not approved for monitoring, or the approval was "
                        + "withdrawn"));
        if (!ready) {
            LOG.info("{}: not ready for an official run", runId);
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
        MonitoringTarget target = found.get().target();
        List<AccessCheckResult.Entry> entries = target.resources().stream()
                .map(resource -> entry(target.projectId(), resource, now)).toList();
        JsonFiles.write(data.accessCheckResult(id),
                new AccessCheckResult(found.get().token(), now, entries, discover(target)));
    }

    /**
     * What else the project holds, so that the portal can tell whether the application named everything that serves it.
     * A kind that cannot be listed is reported with its reason; nothing is guessed.
     */
    private AccessCheckResult.Discovery discover(MonitoringTarget target) {
        List<MonitoredResource> found = new ArrayList<>();
        Map<ResourceType, MissingReason> unlisted = new EnumMap<>(ResourceType.class);
        for (ResourceCollector collector : collectors) {
            if (collector.type().limit() == 0) {
                continue;
            }
            try {
                found.addAll(collector.list(target.projectId()));
            } catch (GoogleException e) {
                unlisted.put(collector.type(), e.reason());
            }
        }
        List<AccessCheckResult.Link> linked = new ArrayList<>();
        target.resources().stream().filter(resource -> resource.type() == ResourceType.CLOUD_RUN).forEach(service -> {
            try {
                linked.addAll(cloudRun.links(target.projectId(), service));
            } catch (GoogleException e) {
                // The entry of the service says already why it cannot be read.
            }
        });
        return new AccessCheckResult.Discovery(found, linked, unlisted);
    }

    private AccessCheckResult.Entry entry(String projectId, MonitoredResource resource, Instant now) {
        return read(projectId, resource, now).entry();
    }

    /** What could be read of one resource, and its configuration when that could be read. */
    private record Reading(AccessCheckResult.Entry entry, Snapshot snapshot) {
    }

    private Reading read(String projectId, MonitoredResource resource, Instant now) {
        ResourceCollector collector =
                collectors.stream().filter(one -> one.type() == resource.type()).findFirst().orElseThrow();
        Snapshot snapshot = null;
        MissingReason configuration = null;
        try {
            snapshot = collector.configuration(projectId, resource, now);
        } catch (GoogleException e) {
            configuration = e.reason();
        }
        return new Reading(new AccessCheckResult.Entry(resource, configuration,
                problem(() -> collector.requireReadable(projectId, resource, now))), snapshot);
    }

    /**
     * Keeps the configurations that the readiness check has just read in the result of the run, while it runs. With
     * several executions this is the reading between two of them, before and after each one (decision 108); the worker
     * waits for one before it starts the next execution. Nothing is kept before the result exists: it begins with a
     * reading of its own.
     */
    private void keep(MonitoringRequest request, List<Reading> readings) {
        Optional<MonitoringResult> found = read(data.monitoringResult(request.runId()), MonitoringResult.class)
                .filter(result -> result.token().equals(request.token()) && !result.finished());
        if (found.isEmpty()) {
            return;
        }
        Map<MonitoredResource, Snapshot> read = new HashMap<>();
        readings.stream().filter(reading -> reading.snapshot() != null)
                .forEach(reading -> read.put(reading.entry().resource(), reading.snapshot()));
        MonitoringResult kept = RunCollection.withReadings(found.get(), read);
        if (!kept.equals(found.get())) {
            store(request, kept);
        }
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

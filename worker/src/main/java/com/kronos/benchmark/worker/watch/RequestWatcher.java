package com.kronos.benchmark.worker.watch;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.BusyException;
import com.kronos.benchmark.worker.exception.CancelledException;
import com.kronos.benchmark.worker.model.RunSpecs;
import com.kronos.benchmark.worker.run.BenchmarkRunner;
import com.kronos.benchmark.worker.run.Cancellation;
import com.kronos.benchmark.worker.run.Maintenance;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

/**
 * Runs the requests of the portal one after another, with the same code as the command line. Between runs it holds no
 * lock, so the command line stays usable.
 */
public final class RequestWatcher {

    private static final Logger LOG = LoggerFactory.getLogger(RequestWatcher.class);
    private static final Duration STEP = Duration.ofSeconds(1);
    /** An old request must not surprise anyone by starting after hours without a worker. */
    private static final Duration LONGEST_WAIT = Duration.ofMinutes(10);

    private final WorkerEnvironment environment;
    private final DataLayout data;
    private final Cancellation stop;
    private final RunRequests requests;
    private final Leftovers leftovers;
    private final ReadinessGate readiness;

    public RequestWatcher(WorkerEnvironment environment, Cancellation stop) {
        this(environment, stop, new ReadinessGate(environment.data()));
    }

    RequestWatcher(WorkerEnvironment environment, Cancellation stop, ReadinessGate readiness) {
        this.environment = environment;
        this.data = environment.data();
        this.stop = stop;
        this.requests = new RunRequests(data);
        this.leftovers = new Leftovers(environment);
        this.readiness = readiness;
    }

    /** Returns when the worker should stop. Call it from a thread that lives until then, because it starts k6. */
    public void watch() {
        LOG.info("Waiting for requests");
        try (Pulse pulse = new Pulse(data, requests, stop)) {
            leftovers.completeRuns();
            while (!stop.isRequested()) {
                step(pulse);
                stop.pause(STEP);
            }
        } catch (CancelledException e) {
            LOG.info("Stopped");
        }
    }

    private void step(Pulse pulse) {
        try {
            leftovers.recoverIfNeeded();
            requests.nextCleanup().ifPresent(this::cleanUp);
            requests.next().ifPresent(runId -> handle(runId, pulse));
        } catch (KronosException e) {
            LOG.error("{}", e.getMessage());
        } catch (RuntimeException e) {
            // Messages of other libraries may quote confidential data.
            LOG.error("Internal error {}", e.getClass().getName());
        }
    }

    /**
     * Removes the kept test data of a run, because a person asked for it. While another worker is busy the request
     * waits. Afterwards it is done, also when the cleanup failed: the marker keeps the reason, and a person decides
     * whether to try again. Two requests for the same run are one file, and a run without open batches needs nothing.
     */
    void cleanUp(String runId) {
        try {
            List<String> problems = new Maintenance(environment, ManagementKey.storedIn(environment.secretsDirectory()))
                    .cleanUpRun(runId);
            problems.forEach(problem -> LOG.warn("{}: {}", runId, problem));
            if (problems.isEmpty()) {
                LOG.info("{}: the test data is removed", runId);
            }
        } catch (BusyException e) {
            LOG.debug("Another worker is running");
            return;
        } catch (KronosException e) {
            LOG.warn("{}: the cleanup was not possible. {}", runId, e.getMessage());
        }
        requests.cleanupDone(runId);
    }

    /** A request stays in its folder while another worker is busy. In every other case it is done afterwards. */
    void handle(String runId, Pulse pulse) {
        if (Files.exists(data.runSpec(runId)) || Files.exists(data.status(runId))) {
            // An earlier worker died while it was working on it. Starting again would hide that.
            requests.done(runId);
            return;
        }
        try {
            if (requests.isCancelled(runId)) {
                throw new CancelledException();
            }
            start(read(runId), pulse);
        } catch (BusyException e) {
            LOG.debug("Another worker is running");
            return;
        } catch (CancelledException e) {
            notStarted(runId, "Cancelled before it started");
        } catch (InvalidConfigurationException e) {
            ValidationIssue first = e.issues().getFirst();
            notStarted(runId, e.getMessage() + ". " + first.location() + ": " + first.message());
        } catch (KronosException e) {
            notStarted(runId, e.getMessage());
        } catch (RuntimeException e) {
            LOG.error("{}: internal error {}", runId, e.getClass().getName());
            notStarted(runId, "Internal error in Kronos: " + e.getClass().getSimpleName());
        } finally {
            pulse.idle();
        }
        requests.done(runId);
        leftovers.completeRuns();
    }

    private RunRequest read(String runId) {
        JsonNode document = JsonFiles.read(data.request(runId), JsonNode.class);
        List<ValidationIssue> issues = ContractSchema.RUN_REQUEST.validate(document);
        if (!issues.isEmpty()) {
            throw new KronosException("The request breaks its schema at " + issues.getFirst().location() + ": "
                    + issues.getFirst().message());
        }
        RunRequest request = JsonMappers.standard().treeToValue(document, RunRequest.class);
        if (!request.runId().equals(runId)) {
            throw new KronosException("The request has another run ID than its file");
        }
        if (request.requestedAt().plus(LONGEST_WAIT).isBefore(Instant.now())) {
            throw new KronosException("No worker was free within " + LONGEST_WAIT.toMinutes() + " minutes");
        }
        return request;
    }

    private void start(RunRequest request, Pulse pulse) {
        ParticipantConfiguration configuration =
                new ConfigurationReader().read(request.configuration().toString()).configuration();
        Cancellation cancellation = new Cancellation();
        pulse.working(request.runId(), cancellation);
        if (request.evidenceRequired()) {
            LOG.info("{}: waiting for the monitor to confirm that it can read everything", request.runId());
            readiness.await(request.runId(), cancellation, () -> requests.isCancelled(request.runId()));
        }
        LOG.info("Starting {}", request.runId());
        Consumer<Instant> beforeNextExecution = !request.evidenceRequired() ? loadEnd -> { } : loadEnd -> {
            LOG.info("{}: waiting for the monitor to read the configuration between two executions", request.runId());
            if (!readiness.awaitConfiguration(request.runId(), loadEnd, cancellation)) {
                LOG.warn("{}: the monitor has not read the configuration between two executions. The run goes on; "
                        + "its official record shows the gap", request.runId());
            }
        };
        new BenchmarkRunner(environment, ManagementKey.storedIn(environment.secretsDirectory()), cancellation,
                beforeNextExecution).run(
                RunSpecs.create(request, configuration.money(), new SecureRandom().nextInt(Integer.MAX_VALUE)),
                configuration, request.cleanUpFirst());
    }

    /** A run that had already begun is completed from its saved files instead. */
    private void notStarted(String runId, String detail) {
        LOG.warn("{}: {}", runId, detail);
        if (!Files.exists(data.runSpec(runId))) {
            JsonFiles.write(data.status(runId), RunStatus.notStarted(runId, Instant.now(), detail));
        }
    }
}

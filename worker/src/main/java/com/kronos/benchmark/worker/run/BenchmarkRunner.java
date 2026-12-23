package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.RunStatus.Stage;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.validator.OfficialPrice;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.RefusedException;
import com.kronos.benchmark.worker.load.K6Runner;
import com.kronos.benchmark.worker.lock.LoadLock;
import com.kronos.benchmark.worker.lock.WorkerLock;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.state.ActiveRun;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.RunDirectory;
import com.kronos.benchmark.worker.state.StateStore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs a complete benchmark: locks, recovery of an earlier batch, all workloads, result. */
public final class BenchmarkRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BenchmarkRunner.class);

    private final WorkerEnvironment environment;
    private final KeySource keys;
    private final Cancellation cancellation;
    private final Consumer<Instant> beforeNextExecution;

    public BenchmarkRunner(WorkerEnvironment environment, KeySource keys, Cancellation cancellation) {
        this(environment, keys, cancellation, loadEnd -> { });
    }

    /**
     * @param beforeNextExecution called before every execution but the first, with the end of the previous load. It may
     *                            wait, never longer than a few minutes, and must not throw
     */
    public BenchmarkRunner(WorkerEnvironment environment, KeySource keys, Cancellation cancellation,
            Consumer<Instant> beforeNextExecution) {
        this.environment = environment;
        this.keys = keys;
        this.cancellation = cancellation;
        this.beforeNextExecution = beforeNextExecution;
    }

    /** Runs all workloads of the specification. A refused start changes nothing. */
    public RunResult run(RunSpec spec, ParticipantConfiguration configuration) {
        return run(spec, configuration, List.of());
    }

    /**
     * The same, after removing the kept test data that a person agreed to remove for this start.
     *
     * @param cleanUpFirst IDs of kept batches that may be removed first. The run starts only when all of them are
     *                     confirmed clean
     */
    public RunResult run(RunSpec spec, ParticipantConfiguration configuration, List<String> cleanUpFirst) {
        OfficialPrice.check(spec.preset(), configuration.money());
        Participant participant = Participant.connect(configuration, keys, environment.targets());
        String ownerId = UUID.randomUUID().toString();
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            LoadLock loadLock = new LoadLock(environment.stateDirectory());
            loadLock.requireFree();
            StateStore state = new StateStore(environment.stateDirectory(), lock, ownerId);
            recoverEarlierBatches(state, configuration, cleanUpFirst);

            state.begin(new ActiveRun(spec.runId(), ownerId, configuration.application().id(), spec.createdAt(),
                    spec.createdAt().plus(longest(spec))));
            RunDirectory files = new RunDirectory(environment.runsDirectory(), spec.runId());
            files.writeSpec(spec);
            K6Runner k6 = new K6Runner(environment.k6Directory(), loadLock, cancellation);
            ExecutionRunner runner = new ExecutionRunner(spec, participant, state, files,
                    environment.runtimeDirectory(), k6, loadLock, cancellation);
            RunResult result = RunResults.publish(files, runAll(spec, participant, runner, files));
            state.end();
            return result;
        }
    }

    private static Duration longest(RunSpec spec) {
        return spec.workloads().stream()
                .map(workload -> ExecutionRunner.longest(spec, workload))
                .reduce(Duration.ZERO, Duration::plus);
    }

    /** Removes the test data that stands in the way of this run, see {@link #inTheWay}. */
    private void recoverEarlierBatches(StateStore state, ParticipantConfiguration configuration,
            List<String> cleanUpFirst) {
        String applicationId = configuration.application().id();
        String address = configuration.application().baseUrl();
        Recovery recovery = new Recovery(environment, state);
        for (OpenBatch batch : inTheWay(state.openBatches(), applicationId, address, cleanUpFirst)) {
            // Today's settings are a second chance only for the same application at the same address (decision 24).
            boolean sameTarget = batch.applicationId().equals(applicationId) && batch.baseUrl().equals(address);
            recovery.recover(batch, keys, sameTarget ? configuration : null);
        }
        recovery.finishDeadRuns();
    }

    /**
     * The batches to remove before a run of this application at this address: those of the same application, and those
     * of any application at the same address. Kept test data is removed only with the consent of a person, and nothing
     * is removed unless every kept batch in the way has that consent.
     *
     * @throws RefusedException when a kept batch has no consent, or a leftover of this application is at another address
     */
    static List<OpenBatch> inTheWay(
            List<OpenBatch> open, String applicationId, String address, List<String> cleanUpFirst) {
        List<OpenBatch> inTheWay = open.stream()
                .filter(batch -> batch.applicationId().equals(applicationId) || batch.baseUrl().equals(address))
                .toList();
        for (OpenBatch batch : inTheWay) {
            if (batch.retained() && !cleanUpFirst.contains(batch.batchId())) {
                throw new RefusedException("Test data of run " + batch.runId() + " (batch " + batch.batchId()
                        + ") of " + batch.applicationId() + " at " + batch.baseUrl() + " is kept until it is cleaned "
                        + "up. Clean it up first, in the portal or with the recover command");
            }
            if (!batch.retained() && !batch.baseUrl().equals(address)) {
                throw new RefusedException("An earlier batch of this application is still open at "
                        + batch.baseUrl() + ". Use the recover command first");
            }
        }
        return inTheWay;
    }

    private RunResult runAll(
            RunSpec spec, Participant participant, ExecutionRunner runner, RunDirectory files) {
        List<ExecutionResult> executions = new ArrayList<>();
        for (Workload workload : spec.workloads()) {
            int number = executions.size() + 1;
            if (number > 1) {
                beforeNextExecution.accept(loadEnd(executions.getLast()));
                if (cancellation.isRequested()) {
                    break;
                }
            }
            ExecutionResult execution = runner.run(workload, stage -> {
                LOG.info("{} ({} of {}): {}", workload.id(), number, spec.workloads().size(), stage);
                files.writeStatus(status(spec, workload, number, stage));
            }, number == spec.workloads().size());
            executions.add(execution);
            if (!execution.cleanup().confirmed() || cancellation.isRequested()) {
                break;
            }
        }
        // The login check (AuthenticationRunner) is not part of a benchmark: it is not an official requirement, and it
        // would need a batch of its own beside the kept test data of the last execution.
        return RunResults.combine(spec, participant.configuration().application(), executions,
                cancellation.isRequested(), List.of(), null);
    }

    private static Instant loadEnd(ExecutionResult execution) {
        return execution.timing() != null && execution.timing().loadEndedAt() != null
                ? execution.timing().loadEndedAt() : Instant.now();
    }

    private static RunStatus status(RunSpec spec, Workload workload, int number, Stage stage) {
        return new RunStatus("1", spec.runId(), RunStatus.State.RUNNING, stage, workload.id(), number,
                spec.workloads().size(), Instant.now(), null, null);
    }
}

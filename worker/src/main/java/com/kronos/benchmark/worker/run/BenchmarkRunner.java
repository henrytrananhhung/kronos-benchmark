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
import com.kronos.benchmark.worker.result.Conformance;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs a complete benchmark: locks, recovery of an earlier batch, all workloads, result. */
public final class BenchmarkRunner {

    private static final Logger LOG = LoggerFactory.getLogger(BenchmarkRunner.class);

    private final WorkerEnvironment environment;
    private final KeySource keys;
    private final Cancellation cancellation;

    public BenchmarkRunner(WorkerEnvironment environment, KeySource keys, Cancellation cancellation) {
        this.environment = environment;
        this.keys = keys;
        this.cancellation = cancellation;
    }

    /** Runs all workloads of the specification. A refused start changes nothing. */
    public RunResult run(RunSpec spec, ParticipantConfiguration configuration) {
        OfficialPrice.check(spec.preset(), configuration.money());
        Participant participant = Participant.connect(configuration, keys, environment.allowPrivateTargets());
        String ownerId = UUID.randomUUID().toString();
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            LoadLock loadLock = new LoadLock(environment.stateDirectory());
            loadLock.requireFree();
            StateStore state = new StateStore(environment.stateDirectory(), lock, ownerId);
            recoverEarlierBatches(state, configuration);

            state.begin(new ActiveRun(spec.runId(), ownerId, configuration.application().id(), spec.createdAt(),
                    spec.createdAt().plus(longest(spec))));
            RunDirectory files = new RunDirectory(environment.runsDirectory(), spec.runId());
            files.writeSpec(spec);
            K6Runner k6 = new K6Runner(environment.k6Directory(), loadLock, cancellation);
            ExecutionRunner runner = new ExecutionRunner(spec, participant, state, files,
                    environment.runtimeDirectory(), k6, loadLock, cancellation);
            RunResult result = RunResults.publish(files, runAll(spec, participant, state, runner, files));
            state.end();
            return result;
        }
    }

    private static Duration longest(RunSpec spec) {
        return spec.workloads().stream()
                .map(workload -> ExecutionRunner.longest(spec, workload))
                .reduce(AuthenticationRunner.LONGEST, Duration::plus);
    }

    private void recoverEarlierBatches(StateStore state, ParticipantConfiguration configuration) {
        Recovery recovery = new Recovery(environment, state);
        for (OpenBatch batch : state.openBatches()) {
            if (!batch.applicationId().equals(configuration.application().id())) {
                continue;
            }
            String address = batch.configuration().at("/application/baseUrl").asString();
            if (!address.equals(configuration.application().baseUrl())) {
                throw new RefusedException("An earlier batch of this application is still open at " + address
                        + ". Use the recover command first");
            }
            recovery.recover(batch, keys, configuration);
        }
        recovery.finishDeadRuns();
    }

    private RunResult runAll(
            RunSpec spec, Participant participant, StateStore state, ExecutionRunner runner, RunDirectory files) {
        List<ExecutionResult> executions = new ArrayList<>();
        for (Workload workload : spec.workloads()) {
            int number = executions.size() + 1;
            ExecutionResult execution = runner.run(workload, stage -> {
                LOG.info("{} ({} of {}): {}", workload.id(), number, spec.workloads().size(), stage);
                files.writeStatus(status(spec, workload, number, stage));
            });
            executions.add(execution);
            if (!execution.cleanup().confirmed() || cancellation.isRequested()) {
                break;
            }
        }
        Conformance conformance = null;
        ExecutionResult last = executions.getLast();
        // Without a load or with test data left over, these requests would only repeat the same problem.
        if (!cancellation.isRequested() && last.metrics() != null && last.cleanup().confirmed()) {
            LOG.info("Checking that the business APIs need a login");
            files.writeStatus(status(spec, last.workload(), executions.size(), Stage.VERIFY));
            conformance = new AuthenticationRunner(spec, participant, state, cancellation).run();
        }
        return RunResults.combine(spec, participant.configuration().application(), executions,
                cancellation.isRequested(), List.of(), conformance);
    }

    private static RunStatus status(RunSpec spec, Workload workload, int number, Stage stage) {
        return new RunStatus("1", spec.runId(), RunStatus.State.RUNNING, stage, workload.id(), number,
                spec.workloads().size(), Instant.now(), null, null);
    }
}

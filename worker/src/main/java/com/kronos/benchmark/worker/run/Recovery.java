package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.RunDirectory;
import com.kronos.benchmark.worker.state.StateStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finishes what a dead worker left behind. The caller holds the worker lock and has checked the load lock, which
 * together prove that neither the old worker nor its k6 is alive.
 */
public final class Recovery {

    private static final Logger LOG = LoggerFactory.getLogger(Recovery.class);

    private final WorkerEnvironment environment;
    private final StateStore state;

    public Recovery(WorkerEnvironment environment, StateStore state) {
        this.environment = environment;
        this.state = state;
    }

    /**
     * Cleans one batch at the address where it was created. Its marker is removed only when the application confirms
     * that nothing is left, so a failed recovery keeps the application blocked.
     */
    public void recover(OpenBatch batch, ManagementKey key) {
        LOG.info("Recovering {}", batch.batchId());
        ParticipantConfiguration configuration =
                JsonMappers.standard().treeToValue(batch.configuration(), ParticipantConfiguration.class);
        Participant participant = Participant.connect(configuration, key, environment.allowPrivateTargets());
        CleanupResult cleanup = new BatchCleaner(participant.management()).clean(batch.runId(), batch.batchId());
        if (!cleanup.confirmed()) {
            throw new ParticipantException("The earlier batch " + batch.batchId() + " could not be cleaned up, so "
                    + batch.applicationId() + " stays blocked. " + cleanup.detail());
        }
        RunDirectory files = new RunDirectory(environment.runsDirectory(), batch.runId());
        if (files.hasSpec() && !files.hasResult()) {
            ExecutionResult execution = files.readExecution(batch.workload().id())
                    .orElseGet(() -> ExecutionResults.unfinished(batch.workload(), batch.batchId()));
            files.writeExecution(ExecutionResults.withCleanup(execution, cleanup));
        }
        state.close(batch.batchId());
        LOG.info("{} is clean", batch.batchId());
    }

    /**
     * Writes the missing results of dead runs from their saved executions, and returns the run IDs. Holding both locks
     * proves that no run is alive, so every run without a result is a dead one. A run with an open batch has to wait
     * for {@link #recover}.
     */
    public List<String> finishDeadRuns() {
        Set<String> waiting = state.openBatches().stream().map(OpenBatch::runId).collect(Collectors.toSet());
        List<String> finished = new ArrayList<>();
        for (String runId : RunDirectory.list(environment.runsDirectory())) {
            RunDirectory files = new RunDirectory(environment.runsDirectory(), runId);
            if (waiting.contains(runId) || !files.hasSpec() || files.isFinished()) {
                continue;
            }
            try {
                finish(files);
                finished.add(runId);
                LOG.info("Completed the files of {}", runId);
            } catch (KronosException e) {
                // One damaged folder must not block every later run.
                LOG.warn("Run {} cannot be completed. {}", runId, e.getMessage());
            }
        }
        return finished;
    }

    private static void finish(RunDirectory files) {
        if (files.hasResult()) {
            RunResults.finishStatus(files, files.readResult());
            return;
        }
        RunSpec spec = files.readSpec();
        ParticipantConfiguration configuration =
                JsonMappers.standard().treeToValue(spec.configuration(), ParticipantConfiguration.class);
        List<ExecutionResult> executions = spec.workloads().stream()
                .map(workload -> files.readExecution(workload.id()))
                .flatMap(Optional::stream)
                .toList();
        RunResults.publish(files, RunResults.combine(spec, configuration.application(), executions, false,
                List.of("The worker ended before it wrote the result. "
                        + "The result was completed afterwards from the saved executions")));
    }
}

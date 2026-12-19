package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.RunDirectory;
import com.kronos.benchmark.worker.state.StateStore;
import java.time.Instant;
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
    public void recover(OpenBatch batch, KeySource keys) {
        recover(batch, keys, null);
    }

    /**
     * The same, with a second chance. The batch was created with the configuration of its run, so that one comes first.
     * If its management paths or the way of sending the key were wrong, every cleanup would fail forever, and nobody could correct it.
     *
     * @param current the configuration of today, or null. It is used only for the same address
     */
    void recover(OpenBatch batch, KeySource keys, ParticipantConfiguration current) {
        LOG.info("Recovering {}", batch.batchId());
        ParticipantConfiguration original =
                JsonMappers.standard().treeToValue(batch.configuration(), ParticipantConfiguration.class);
        CleanupResult cleanup = cleanUp(batch, original, keys);
        if (!cleanup.confirmed() && current != null && isCorrected(original, current)) {
            LOG.warn("{}. Trying again with the corrected management settings", cleanup.detail());
            cleanup = cleanUp(batch, current, keys);
        }
        if (!cleanup.confirmed()) {
            // Kept for the people who have to correct it. The marker stays: only a confirmed cleanup removes it.
            state.failed(batch.batchId(), cleanup.detail(), Instant.now());
            throw new ParticipantException("The earlier batch " + batch.batchId() + " could not be cleaned up, so "
                    + batch.applicationId() + " stays blocked. " + cleanup.detail());
        }
        RunDirectory files = new RunDirectory(environment.runsDirectory(), batch.runId());
        if (files.hasSpec() && isWorkload(batch, files.readSpec())) {
            if (batch.retained()) {
                RunResults.cleanedLater(files, batch.workload().id(), cleanup);
            } else if (!files.hasResult()) {
                ExecutionResult execution = files.readExecution(batch.workload().id())
                        .orElseGet(() -> ExecutionResults.unfinished(batch.workload(), batch.batchId()));
                files.writeExecution(ExecutionResults.withCleanup(execution, cleanup));
            }
        }
        state.close(batch.batchId());
        LOG.info("{} is clean", batch.batchId());
    }

    /** The batch of the login check belongs to no workload, so it has no result of its own. */
    private static boolean isWorkload(OpenBatch batch, RunSpec spec) {
        return spec.workloads().stream().anyMatch(workload -> workload.id().equals(batch.workload().id()));
    }

    private CleanupResult cleanUp(OpenBatch batch, ParticipantConfiguration configuration, KeySource keys) {
        Participant participant;
        try {
            participant = Participant.connect(configuration, keys, environment.allowPrivateTargets());
        } catch (KronosException e) {
            // Without the key of that time, the settings of today may still work.
            return new CleanupResult(false, e.getMessage());
        }
        return new BatchCleaner(participant.management()).clean(batch.runId(), batch.batchId());
    }

    private static boolean isCorrected(ParticipantConfiguration original, ParticipantConfiguration current) {
        return original.application().baseUrl().equals(current.application().baseUrl())
                && !(original.managementPaths().equals(current.managementPaths())
                        && original.managementAuth().equals(current.managementAuth()));
    }

    /**
     * Writes the missing results of dead runs from their saved executions, and returns the run IDs. Holding both locks
     * proves that no run is alive, so every run without a result is a dead one. A run with an open batch has to wait
     * for {@link #recover}, unless the batch is kept on purpose: its execution was saved before it was kept.
     */
    public List<String> finishDeadRuns() {
        Set<String> waiting = state.openBatches().stream().filter(batch -> !batch.retained())
                .map(OpenBatch::runId).collect(Collectors.toSet());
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
                        + "The result was completed afterwards from the saved executions"), null));
    }
}

package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.Verdict;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.RunDirectory;
import com.kronos.benchmark.worker.state.StateStore;
import java.time.Instant;
import java.util.List;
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
    private final ManagementKey key;

    public Recovery(WorkerEnvironment environment, StateStore state, ManagementKey key) {
        this.environment = environment;
        this.state = state;
        this.key = key;
    }

    /**
     * Cleans one batch at the address where it was created. Its marker is removed only when the application confirms
     * that nothing is left, so a failed recovery keeps the application blocked.
     */
    public void recover(OpenBatch batch) {
        LOG.info("Recovering {}", batch.batchId());
        ParticipantConfiguration configuration =
                JsonMappers.standard().treeToValue(batch.configuration(), ParticipantConfiguration.class);
        Participant participant = Participant.connect(configuration, key, environment.allowPrivateTargets());
        CleanupResult cleanup = new BatchCleaner(participant.management()).clean(batch.runId(), batch.batchId());
        if (!cleanup.confirmed()) {
            throw new ParticipantException("The earlier batch " + batch.batchId() + " could not be cleaned up, so "
                    + batch.applicationId() + " stays blocked. " + cleanup.detail());
        }
        writeMissingResult(batch, configuration, cleanup);
        state.close(batch.batchId());
        LOG.info("{} is clean", batch.batchId());
    }

    private void writeMissingResult(
            OpenBatch batch, ParticipantConfiguration configuration, CleanupResult cleanup) {
        RunDirectory files = new RunDirectory(environment.runsDirectory(), batch.runId());
        if (!files.hasSpec() || files.hasResult()) {
            return;
        }
        RunSpec spec = files.readSpec();
        ExecutionResult execution = new ExecutionResult(batch.workload(), batch.batchId(), Verdict.INCOMPLETE, null,
                null, List.of(), null, null, cleanup, List.of("The worker ended before the test was finished"));
        ResultPublisher.publish(files, new RunResult("1", spec.runId(), configuration.application(), spec.preset(),
                spec.createdAt(), Instant.now(), Verdict.INCOMPLETE, true, ResultPublisher.PROVISIONAL_REASONS, false,
                spec.limits(), List.of(execution),
                List.of("The worker ended before the run was finished. The test data was removed afterwards")));
    }
}

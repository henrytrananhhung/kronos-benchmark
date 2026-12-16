package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.exception.RefusedException;
import com.kronos.benchmark.worker.lock.LoadLock;
import com.kronos.benchmark.worker.lock.WorkerLock;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.StateStore;
import java.util.List;
import java.util.UUID;

/** Cleanup outside a run. It needs the same locks as a run, so it can never disturb one. */
public final class Maintenance {

    private final WorkerEnvironment environment;
    private final ManagementKey key;

    public Maintenance(WorkerEnvironment environment, ManagementKey key) {
        this.environment = environment;
        this.key = key;
    }

    /**
     * What a recovery did.
     *
     * @param batches batches whose test data is removed now
     * @param runs    runs that have a result now
     */
    public record Recovered(List<String> batches, List<String> runs) {
    }

    /** Removes one batch of the application in the configuration. */
    public void cleanUp(ParticipantConfiguration configuration, String batchId) {
        Participant participant = Participant.connect(configuration, key, environment.allowPrivateTargets());
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            new LoadLock(environment.stateDirectory()).requireFree();
            StateStore state = state(lock);
            if (state.openBatches().stream().anyMatch(batch -> batch.batchId().equals(batchId))) {
                throw new RefusedException("This batch belongs to an unfinished run. Use the recover command");
            }
            CleanupResult result = new BatchCleaner(participant.management()).clean(batchId, batchId);
            if (!result.confirmed()) {
                throw new ParticipantException(result.detail());
            }
        }
    }

    /**
     * Recovers the open batches of one application, and completes runs whose worker died before it wrote the result.
     *
     * @param applicationId null when only one application has open batches
     */
    public Recovered recover(String applicationId) {
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            new LoadLock(environment.stateDirectory()).requireFree();
            StateStore state = state(lock);
            List<OpenBatch> batches = state.openBatches().stream()
                    .filter(batch -> applicationId == null || batch.applicationId().equals(applicationId))
                    .toList();
            List<String> applications = batches.stream().map(OpenBatch::applicationId).distinct().toList();
            if (applications.size() > 1) {
                throw new RefusedException("Several applications have open batches: "
                        + String.join(", ", applications) + ". Choose one with --application");
            }
            Recovery recovery = new Recovery(environment, state);
            batches.forEach(batch -> recovery.recover(batch, key));
            List<String> runs = recovery.finishDeadRuns();
            state.forgetDeadRun();
            return new Recovered(batches.stream().map(OpenBatch::batchId).toList(), runs);
        }
    }

    /** Completes runs whose worker died, and returns their IDs. It needs no key, because nothing is sent. */
    public List<String> completeRuns() {
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            new LoadLock(environment.stateDirectory()).requireFree();
            StateStore state = state(lock);
            List<String> runs = new Recovery(environment, state).finishDeadRuns();
            state.forgetDeadRun();
            return runs;
        }
    }

    private StateStore state(WorkerLock lock) {
        return new StateStore(environment.stateDirectory(), lock, UUID.randomUUID().toString());
    }
}

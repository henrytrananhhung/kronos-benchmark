package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.exception.RefusedException;
import com.kronos.benchmark.worker.lock.LoadLock;
import com.kronos.benchmark.worker.lock.WorkerLock;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.StateStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Cleanup outside a run. It needs the same locks as a run, so it can never disturb one. */
public final class Maintenance {

    private final WorkerEnvironment environment;
    private final KeySource keys;

    public Maintenance(WorkerEnvironment environment, KeySource keys) {
        this.environment = environment;
        this.keys = keys;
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
        Participant participant = Participant.connect(configuration, keys, environment.allowPrivateTargets());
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
     * Recovers the open batches of one application, also kept ones, and completes runs whose worker died before it
     * wrote the result. This is the command of a person.
     *
     * @param applicationId null when only one application has open batches
     */
    public Recovered recover(String applicationId) {
        return recover(applicationId, true);
    }

    /** The same without the batches that are kept on purpose: what the worker does by itself. */
    public Recovered recoverLeftovers(String applicationId) {
        return recover(applicationId, false);
    }

    /**
     * Removes the test data of one run, because a person asked for it. Every open batch of the run is cleaned at the
     * address and with the settings of its run. A batch that cannot be cleaned keeps its marker and the reason.
     *
     * @return the problems, empty when everything is clean
     */
    public List<String> cleanUpRun(String runId) {
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            new LoadLock(environment.stateDirectory()).requireFree();
            StateStore state = state(lock);
            Recovery recovery = new Recovery(environment, state);
            List<String> problems = new ArrayList<>();
            for (OpenBatch batch : state.openBatches()) {
                if (!batch.runId().equals(runId)) {
                    continue;
                }
                try {
                    recovery.recover(batch, keys);
                } catch (KronosException e) {
                    problems.add(e.getMessage());
                }
            }
            recovery.finishDeadRuns();
            state.forgetDeadRun();
            return problems;
        }
    }

    private Recovered recover(String applicationId, boolean withKept) {
        try (WorkerLock lock = WorkerLock.acquire(environment.stateDirectory())) {
            new LoadLock(environment.stateDirectory()).requireFree();
            StateStore state = state(lock);
            List<OpenBatch> batches = state.openBatches().stream()
                    .filter(batch -> applicationId == null || batch.applicationId().equals(applicationId))
                    .filter(batch -> withKept || !batch.retained())
                    .toList();
            List<String> applications = batches.stream().map(OpenBatch::applicationId).distinct().toList();
            if (applications.size() > 1) {
                throw new RefusedException("Several applications have open batches: "
                        + String.join(", ", applications) + ". Choose one with --application");
            }
            Recovery recovery = new Recovery(environment, state);
            batches.forEach(batch -> recovery.recover(batch, keys));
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

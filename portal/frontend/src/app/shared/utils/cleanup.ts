import { filter, map, Observable, of, switchMap } from 'rxjs';
import { RunsService } from '../../core/services/runs.service';
import { ConfirmationFact } from '../components/confirmation-dialog/confirmation-dialog.component';
import { ConfirmationService } from '../components/confirmation-dialog/confirmation.service';
import { PendingCleanup, RunProgress, StartRun, WorkerStatus } from '../models/run.model';

/** What a cleanup removes, named so that nobody can mistake the application or the batch. */
export function cleanupFacts(pending: PendingCleanup): ConfirmationFact[] {
  return [
    { label: 'Application ID', value: pending.applicationId, strong: true },
    { label: 'Base URL', value: pending.baseUrl },
    { label: 'Run ID', value: pending.runId },
    ...pending.batchIds.map((batchId) => ({ label: 'Batch ID', value: batchId })),
  ];
}

/**
 * Test data of other runs of this application or at this address, for showing. Whether a start may go ahead is decided
 * by the backend.
 */
export function pendingNear(
  worker: WorkerStatus | null,
  applicationId: string | null | undefined,
  baseUrl: string | null | undefined,
  exceptRunId: string | null | undefined,
): PendingCleanup[] {
  return (worker?.pendingCleanups ?? []).filter(
    (pending) =>
      pending.runId !== exceptRunId &&
      (pending.applicationId === applicationId || (!!baseUrl && pending.baseUrl === baseUrl)),
  );
}

/**
 * Starts a run. When test data of earlier runs is in the way, it asks first, and the worker removes exactly the
 * confirmed batches before the start. Without a confirmation nothing is removed and nothing starts: the result then
 * completes without a value.
 *
 * @param asking called before the question is shown
 */
export function startAfterCleanup(
  runs: RunsService,
  confirmation: ConfirmationService,
  run: StartRun,
  asking: () => void = () => undefined,
): Observable<RunProgress> {
  return runs.inTheWay(run.applicationId).pipe(
    switchMap((pending) => {
      if (pending.length === 0) {
        return of(run);
      }
      asking();
      return confirmation
        .ask({
          title: 'Clean up before the new benchmark?',
          text:
            'Test data of an earlier benchmark is still in the application at this target. Kronos removes ' +
            'exactly these batches with your Cleanup API, and starts the new benchmark only when all of them ' +
            'are confirmed clean. If the cleanup fails, the benchmark does not start.',
          facts: pending.flatMap(cleanupFacts),
          action: 'Clean up and start new benchmark',
          keep: 'Cancel',
        })
        .pipe(
          filter(Boolean),
          map(() => ({ ...run, cleanUpFirst: pending.flatMap(({ batchIds }) => batchIds) })),
        );
    }),
    switchMap((confirmed) => runs.start(confirmed)),
  );
}

import { WritableSignal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';
import { WorkerStatus } from '../models/run.model';

/**
 * Keeps the state of the worker on a page up to date, for as long as the component that calls this while it is created.
 *
 * @param ended a benchmark, of anybody, has just ended: the last runs of the applications may have changed
 */
export function followWorker(
  states: Observable<WorkerStatus>,
  worker: WritableSignal<WorkerStatus | null>,
  ended: () => void,
): void {
  states.pipe(takeUntilDestroyed()).subscribe((state) => {
    const before = worker();
    worker.set(state);
    if (before?.busy === true && !state.busy) {
      ended();
    }
  });
}

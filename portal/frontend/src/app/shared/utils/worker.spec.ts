import { DestroyableInjector, Injector, runInInjectionContext, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { WorkerStatus } from '../models/run.model';
import { followWorker } from './worker';

describe('followWorker', () => {
  const state = (busy: boolean) => ({ available: true, busy }) as WorkerStatus;
  let injector: DestroyableInjector;
  let states: Subject<WorkerStatus>;
  const worker = signal<WorkerStatus | null>(null);
  let ended: number;

  beforeEach(() => {
    injector = Injector.create({ providers: [] });
    states = new Subject();
    worker.set(null);
    ended = 0;
    runInInjectionContext(injector, () => followWorker(states, worker, () => ended++));
  });

  it('says once that a benchmark has ended, and not when none was running', () => {
    states.next(state(false));
    expect(ended).toBe(0);
    states.next(state(true));
    states.next(state(true));
    expect(ended).toBe(0);
    states.next(state(false));
    states.next(state(false));
    expect(ended).toBe(1);
    expect(worker()?.busy).toBe(false);
  });

  it('stops with its owner', () => {
    injector.destroy();
    expect(states.observed).toBe(false);
  });
});

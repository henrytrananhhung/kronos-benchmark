import { Injectable, signal } from '@angular/core';
import { OperationName } from '~/shared/models/operations';
import { Preset, WorkloadType } from '~/shared/models/run.model';

/** What was entered in the fields, also when it is not complete or not valid yet. */
export interface RunSettings {
  official: {
    executions: number | null;
    preAllocatedVUs: number | null;
    maxVUs: number | null;
    mix: Record<OperationName, number | null>;
  };
  custom: {
    shape: WorkloadType;
    users: number | null;
    raceUsers: number | null;
    ratePerSecond: number | null;
    durationSeconds: number | null;
    executions: number | null;
    preAllocatedVUs: number | null;
    maxVUs: number | null;
    mix: Record<OperationName, number | null>;
  };
  balance: number | null;
}

/**
 * The benchmark that somebody is about to start. It outlives the page, so that nothing has to be entered again after a
 * correction in My App. A reload of the browser begins with the recommended settings.
 */
@Injectable({ providedIn: 'root' })
export class RunDraft {
  readonly application = signal<string | null>(null);
  readonly preset = signal<Preset>('trial');
  /** Null until the fields were shown once. */
  settings: RunSettings | null = null;
}

export type Preset = 'trial' | 'race' | 'sustained' | 'full';
export type RunState = 'QUEUED' | 'RUNNING' | 'FINISHED' | 'NOT_STARTED';
export type Verdict = 'PASS' | 'FAIL' | 'INCOMPLETE' | 'INVALID';
export type Stage =
  'VALIDATE' | 'SEED' | 'PREPARE' | 'EXECUTE' | 'AUDIT' | 'VERIFY' | 'CLEANUP' | 'PUBLISH';

export interface RunSummary {
  runId: string;
  applicationId: string | null;
  applicationName: string | null;
  preset: Preset | null;
  requestedAt: string;
  state: RunState;
  verdict: Verdict | null;
  /** Whether the preset is an official workload. Java decides this. */
  official: boolean;
  /** For a trial, its size as planned by the worker. A trial may have its own numbers. */
  size: string | null;
}

export interface RunProgress {
  run: RunSummary;
  stage: Stage | null;
  executionId: string | null;
  executionNumber: number;
  executionCount: number;
  updatedAt: string | null;
  workerResponds: boolean;
  cancelRequested: boolean;
  cancellable: boolean;
  /** Why the run was not started. */
  detail: string | null;
}

export interface WorkerStatus {
  available: boolean;
  activeRunId: string | null;
  blockedApplications: string[];
}

/** Missing values mean the default of the worker. */
export interface RunOptions {
  users?: number;
  ratePerSecond?: number;
  durationSeconds?: number;
  maxVUs?: number;
  openingBalance?: number;
}

export interface StartRun {
  applicationId: string;
  preset: Preset;
  options?: RunOptions;
}

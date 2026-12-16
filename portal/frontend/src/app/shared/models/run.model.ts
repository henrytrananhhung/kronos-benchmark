export type Preset = 'trial' | 'race' | 'sustained' | 'full' | 'custom';
/** Java decides the category of a preset. A custom benchmark is never official. */
export type RunCategory = 'TRIAL' | 'OFFICIAL' | 'CUSTOM';
export type WorkloadType = 'RACE' | 'SUSTAINED';
export type RunState = 'QUEUED' | 'RUNNING' | 'FINISHED' | 'NOT_STARTED';
export type Verdict = 'PASS' | 'FAIL' | 'INCOMPLETE' | 'INVALID';
export type Stage =
  'VALIDATE' | 'SEED' | 'PREPARE' | 'EXECUTE' | 'AUDIT' | 'VERIFY' | 'CLEANUP' | 'PUBLISH';

export interface RunSummary {
  runId: string;
  applicationId: string | null;
  applicationName: string | null;
  preset: Preset | null;
  category: RunCategory | null;
  requestedAt: string;
  state: RunState;
  verdict: Verdict | null;
  /** Whether the run is official. Java decides this. */
  official: boolean;
  /** Its size as the worker planned it, with the mix and the number of executions. */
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

/** Shares of the measured operations in percent. Together 100. */
export interface OperationMix {
  reserve: number;
  spaces: number;
  deposit: number;
}

/** Numbers of operations of each kind. */
export interface OperationCounts {
  reserve: number;
  spaces: number;
  deposit: number;
}

/** Missing values mean the default of the worker. Which ones a preset allows, Java decides. */
export interface RunOptions {
  users?: number;
  ratePerSecond?: number;
  durationSeconds?: number;
  preAllocatedVUs?: number;
  maxVUs?: number;
  openingBalance?: number;
  shape?: WorkloadType;
  executions?: number;
  mix?: OperationMix;
}

/** The response cases a run tested: only their meaning, never a literal of the configuration. */
export interface RunCases {
  runId: string;
  /** Whether the saved setup or the management key has changed since the run. */
  outdated: boolean;
  operations: Partial<
    Record<'reserve' | 'spaces' | 'deposit', { as: string | null; reason: string | null }[]>
  >;
}

export interface StartRun {
  applicationId: string;
  preset: Preset;
  options?: RunOptions;
}

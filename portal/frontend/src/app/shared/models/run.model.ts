import { OperationName } from './operations';

export type Preset = 'trial' | 'race' | 'sustained' | 'full' | 'custom';
/** Java decides the category of a preset. A custom benchmark is never official. */
export type RunCategory = 'TRIAL' | 'OFFICIAL' | 'CUSTOM';
export type WorkloadType = 'RACE' | 'SUSTAINED';
export type RunState = 'QUEUED' | 'RUNNING' | 'FINISHED' | 'NOT_STARTED';
export type Verdict = 'PASS' | 'FAIL' | 'INCOMPLETE' | 'INVALID';
export type Stage =
  'VALIDATE' | 'SEED' | 'PREPARE' | 'EXECUTE' | 'AUDIT' | 'VERIFY' | 'CLEANUP' | 'PUBLISH';

/** Whether the test data of a finished run is still in the application. Apart from the verdict. */
export type CleanupState = 'KEPT' | 'CLEANING' | 'FAILED' | 'LEFTOVER' | 'CLEAN';
export type Liveness = 'RUNNING' | 'WAITING' | 'DISCONNECTED';

/** Who may read a report: its owner and administrators, or everybody who may use this Kronos. */
export type Visibility = 'PRIVATE' | 'SHARED';

/** Test data of one run that is still in the application, with the target it was created at. */
export interface PendingCleanup {
  runId: string;
  applicationId: string;
  /** The address in the configuration of that run. */
  baseUrl: string;
  batchIds: string[];
  state: Exclude<CleanupState, 'CLEAN'>;
  /** Why the last cleanup failed. */
  problem: string | null;
  problemAt: string | null;
}

export interface RunSummary {
  runId: string;
  applicationId: string | null;
  applicationName: string | null;
  /** The address in the configuration the run was started with. */
  baseUrl: string | null;
  preset: Preset | null;
  category: RunCategory | null;
  requestedAt: string;
  state: RunState;
  verdict: Verdict | null;
  /** Whether the run is official. Java decides this. */
  official: boolean;
  /** Its size as the worker planned it, with the mix and the number of executions. */
  size: string | null;
  /** Of a custom benchmark, once it is planned. Null for every other kind. */
  shape: WorkloadType | null;
  /** Null while the run is active, when it did not start, and for a report that somebody else shared. */
  cleanup: CleanupState | null;
  /** The owner of the application when the run was started, or null when that is not known. */
  owner: string | null;
  visibility: Visibility;
  /** Whether this person sees the run itself. Otherwise only the copy of the report that its owner published. */
  managed: boolean;
  /** Who started it. Only for the owner, administrators and who started it. Older answers lack it. */
  startedBy?: string | null;
  /**
   * Whether this person may share the report and download all evidence: the application's owner and administrators.
   * Older answers lack it.
   */
  mayShare?: boolean;
  /** Whether this person may stop the run and clean up its test data. Older answers lack it. */
  mayControl?: boolean;
  /**
   * Whether this person may read the full report: everybody with a role on the application. False for the published
   * copy, and for who started the run but whose access has ended. Older answers lack it.
   */
  report?: boolean;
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
  /** Only while the run is active. */
  liveness: Liveness | null;
  workerSeenAt: string | null;
  /** Warm-up and measured time of the current execution as planned, 0 before the worker has planned. */
  plannedLoadSeconds: number;
  plannedLoadTotal: number;
  /** When the load of the current execution should end, only during the load. */
  plannedLoadEndAt: string | null;
  settlementSeconds: number | null;
  pendingCleanup: PendingCleanup | null;
}

export interface WorkerStatus {
  available: boolean;
  /** Whether a benchmark is waiting or running, of whoever it is. */
  busy: boolean;
  /** Null also when the running benchmark belongs to somebody else. */
  activeRunId: string | null;
  blockedApplications: string[];
  seenAt: string | null;
  pendingCleanups: PendingCleanup[];
  /**
   * The run that keeps Kronos busy. Only when you may run its application or follow the run; null for everybody else,
   * and when Kronos is free.
   */
  busyWith?: BusyWith | null;
}

export interface BusyWith {
  runId: string;
  applicationId: string;
  applicationName: string;
  preset: Preset;
  requestedAt: string;
  /** Still waiting for the worker. */
  queued: boolean;
  /** You started it. */
  yours: boolean;
  /** Only for the owner of the application and administrators. */
  startedBy: string | null;
  /** What the worker does now, null while it waits. */
  stage: Stage | null;
  executionNumber: number;
  executionCount: number;
}

/** Shares of the measured operations in percent. Together 100. */
export type OperationMix = Record<OperationName, number>;

/** Numbers of operations of each kind. */
export type OperationCounts = Record<OperationName, number>;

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
  operations: Partial<Record<OperationName, { as: string | null; reason: string | null }[]>>;
}

/** Whether a benchmark could start now. The start checks all of it again, and decides. */
export interface StartReadiness {
  ready: boolean;
  conditions: StartCondition[];
  /** The reading of Google Cloud that the start relies on. Null when it needs none. */
  accessCheck: AccessCheck | null;
}

export interface AccessCheck {
  /** Whether there is no usable reading, and it can be asked for now. */
  needed: boolean;
  checkedAt: string | null;
  validForSeconds: number;
}

export interface StartCondition {
  kind: ConditionKind;
  /** The kind in words. */
  title: string;
  state: ConditionState;
  /** What is wrong or worth knowing, in sentences. */
  details: string[];
  /** Who can change it. Null when nobody has to do anything. */
  who: 'YOU' | 'OWNER' | 'ADMINISTRATOR' | null;
}

export type ConditionKind =
  | 'ROLE'
  | 'CONFIGURATION'
  | 'PRICE'
  | 'KEY'
  | 'TARGET'
  | 'HOSTING'
  | 'PROJECT'
  | 'CLOUD_RUN'
  | 'CLOUD_SQL'
  | 'ACCESS_CHECK'
  | 'CONFIRMATION'
  | 'MONITOR'
  | 'REDIS'
  | 'TEST_DATA'
  | 'RUN_LIMIT'
  | 'KRONOS';

/** MISSING, INVALID and WAITING stop a start. WARNING and OPTIONAL do not. */
export type ConditionState = 'READY' | 'MISSING' | 'INVALID' | 'WAITING' | 'WARNING' | 'OPTIONAL';

export interface StartRun {
  applicationId: string;
  preset: Preset;
  options?: RunOptions;
  /** Batches of kept test data that the user agreed to remove before the start. */
  cleanUpFirst?: string[];
}

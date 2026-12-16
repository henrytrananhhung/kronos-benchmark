import {
  OperationCounts,
  OperationMix,
  Preset,
  RunCategory,
  WorkloadType,
} from '../../../shared/models/run.model';

/** One execution as the worker will plan it. Every number comes from Java. */
export interface PlannedExecution {
  id: string;
  type: WorkloadType;
  users: number;
  spaces: number;
  ratePerSecond: number | null;
  durationSeconds: number | null;
  preAllocatedVUs: number;
  maxVUs: number;
  mix: OperationMix;
  scheduledOperations: number;
  planned: OperationCounts;
  warmUpSeconds: number;
  /** Reads of the parking spaces before the measured part. They are not measured. */
  warmUpOperations: number;
}

export interface WorkloadPreview {
  preset: Preset;
  category: RunCategory;
  official: boolean;
  executions: PlannedExecution[];
  scheduledOperations: number;
  planned: OperationCounts;
}

/** Official requirements, recommended settings and runner limits, kept apart. */
export interface WorkloadSettings {
  official: {
    raceUsers: number;
    spaces: number;
    ratePerSecond: number;
    durationSeconds: number;
    operationsPerExecution: number;
    sustainedUsers: number;
    minPreAllocatedVUs: number;
    minReservePercent: number;
  };
  recommended: {
    executions: number;
    preAllocatedVUs: number;
    maxVUs: number;
    mix: OperationMix;
  };
  limits: {
    users: number;
    ratePerSecond: number;
    durationSeconds: number;
    operationsPerExecution: number;
    virtualUsers: number;
    executions: number;
  };
  trial: PlannedExecution;
  custom: {
    users: number;
    ratePerSecond: number;
    durationSeconds: number;
    raceUsers: number;
    mix: OperationMix;
  };
}

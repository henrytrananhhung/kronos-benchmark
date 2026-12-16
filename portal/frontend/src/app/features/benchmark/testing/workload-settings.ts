import { WorkloadSettings } from '../models/workload.model';

export const MIX = { reserve: 70, spaces: 20, deposit: 10 };

/** Workload settings as the backend sends them. */
export const SETTINGS: WorkloadSettings = {
  official: {
    raceUsers: 1000,
    spaces: 80,
    ratePerSecond: 1500,
    durationSeconds: 180,
    operationsPerExecution: 270000,
    sustainedUsers: 5000,
    minPreAllocatedVUs: 1500,
    minReservePercent: 70,
  },
  recommended: { executions: 1, preAllocatedVUs: 4000, maxVUs: 4000, mix: MIX },
  limits: {
    users: 5000,
    ratePerSecond: 1500,
    durationSeconds: 600,
    operationsPerExecution: 270000,
    virtualUsers: 10000,
    executions: 5,
  },
  trial: {
    id: 'trial',
    type: 'SUSTAINED',
    users: 50,
    spaces: 80,
    ratePerSecond: 20,
    durationSeconds: 15,
    preAllocatedVUs: 20,
    maxVUs: 40,
    mix: MIX,
    scheduledOperations: 300,
    planned: { reserve: 210, spaces: 60, deposit: 30 },
    warmUpSeconds: 3,
    warmUpOperations: 29,
  },
  custom: { users: 50, ratePerSecond: 20, durationSeconds: 15, raceUsers: 1000, mix: MIX },
};

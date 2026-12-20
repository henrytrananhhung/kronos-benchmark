/** The optional, read-only monitoring of an application's Google Cloud resources. The backend judges all of it. */
export type ResourceType = 'CLOUD_RUN' | 'CLOUD_SQL' | 'KRONOS_VM';

/** Whether an application takes part. WAITING: an administrator has to approve the project once. */
export type MonitoringStatus = 'NOT_SET_UP' | 'WAITING' | 'APPROVED';

export interface MonitoredResource {
  type: ResourceType;
  name: string;
  /** Only Cloud Run services have one here. */
  region: string | null;
}

export interface MonitoringSettings {
  status: MonitoringStatus;
  projectId: string | null;
  resources: MonitoredResource[];
  approvedBy: string | null;
  approvedAt: string | null;
  /** How many resources of each kind can be named. */
  limits: Partial<Record<ResourceType, number>>;
  /** What the owner of the project runs once, so that Kronos may read. */
  grantCommands: string[];
  revokeCommands: string[];
  /** Whether the monitor of Kronos has given a sign of life. */
  monitorRunning: boolean;
  /** Whether an access check still waits for its answer. */
  checking: boolean;
  check: AccessCheck | null;
}

export interface AccessCheck {
  checkedAt: string;
  /** A missing reason means that it could be read. */
  resources: {
    resource: MonitoredResource;
    configuration?: MissingReason | null;
    metrics?: MissingReason | null;
  }[];
}

export type MissingReason =
  'NOT_YET_VISIBLE' | 'NO_PERMISSION' | 'NOT_FOUND' | 'NO_DATA' | 'API_DISABLED' | 'ERROR';

export const MISSING_REASONS: Record<MissingReason, string> = {
  NOT_YET_VISIBLE: 'Google has not published it yet',
  NO_PERMISSION: 'Kronos has no permission to read it',
  NOT_FOUND: 'Google knows no resource with this name',
  NO_DATA: 'Google has no measurement for this time',
  API_DISABLED: 'The Google API for it is not enabled',
  ERROR: 'Google did not answer as expected',
};

/** The infrastructure evidence of one run. It never changes a verdict. */
export interface Infrastructure {
  status: InfrastructureStatus;
  /** Whether something may still come, so that asking again makes sense. */
  pending: boolean;
  expectedAt: string | null;
  monitorRunning: boolean;
  /** Whether this person may ask for a collection now. */
  collectable: boolean;
  resources: InfrastructureResource[];
  /** The computer of Kronos as Google sees it. Null when it was not measured. */
  kronos: InfrastructureResource | null;
  executions: GeneratorExecution[];
}

export type InfrastructureStatus =
  | 'OFF'
  | 'NOT_RECORDED'
  | 'NOT_SET_UP'
  | 'NOT_APPROVED'
  | 'WITHDRAWN'
  | 'WAITING'
  | 'NO_LOAD'
  | ResourceStatus;
export type ResourceStatus = 'PENDING' | 'COLLECTED' | 'PARTIAL' | 'UNAVAILABLE';

export interface InfrastructureResource {
  id: string;
  type: ResourceType;
  /** Neutral, such as "Cloud Run service 1". */
  label: string;
  /** Only for the owner of the application and administrators. */
  names: {
    projectId: string;
    name: string;
    region: string | null;
    revision: string | null;
  } | null;
  status: ResourceStatus;
  configurations: ConfigurationSnapshot[];
  /** Null when it was read only once. */
  configurationChanged: boolean | null;
  configurationProblem: MissingReason | null;
  executions: { executionId: string; metrics: InfrastructureMetric[] }[];
}

export interface ConfigurationSnapshot {
  capturedAt: string;
  /** When it was read. It is what was set at that moment, not a measurement of the load. */
  moment: 'BEFORE_LOAD' | 'DURING_LOAD' | 'AFTER_LOAD';
  settings: ConfiguredValue[];
}

export interface ConfiguredValue {
  id: string;
  label: string;
  value: string;
  unit?: string | null;
}

/** Values that are missing are left out or null, never zero. */
export interface InfrastructureMetric {
  id: string;
  label: string;
  group:
    'TRAFFIC' | 'LATENCY' | 'INSTANCES' | 'CPU' | 'MEMORY' | 'CONNECTIONS' | 'DISK' | 'NETWORK';
  unit: string;
  /** The ID of the configured value that limits it. */
  setting?: string | null;
  kind: 'OBSERVED' | 'ESTIMATED' | 'DERIVED';
  essential: boolean;
  aggregation?: 'AVERAGE' | 'PERCENTILE' | 'TOTAL' | null;
  /** Over the minutes that lie completely inside the load. */
  overall?: number | null;
  /** The highest of all minutes that touch the load. */
  highestMinute?: number | null;
  /** One for each minute, by the middle of the minute in seconds since the start of the measured load. */
  points: { second: number; value: number | null }[];
  missing?: MissingReason | null;
}

/** The load generator during one execution, as the worker recorded it every second. */
export interface GeneratorExecution {
  id: string;
  timing: LoadTiming | null;
  generator: { second: number; values: GeneratorSample }[];
}

/** When the load really ran, by the clock of the computer that sent it. */
export interface LoadTiming {
  loadStartedAt: string;
  measuredFrom?: string | null;
  measuredTo?: string | null;
  loadEndedAt: string;
}

export interface GeneratorSample {
  at: number;
  machineCpuPercent: number | null;
  machineMemoryPercent: number | null;
  k6CpuPercent: number | null;
  k6MemoryMegabytes: number | null;
  receivedBytes: number | null;
  sentBytes: number | null;
  retransmittedSegments: number | null;
  failedConnections: number | null;
  connections: number | null;
}

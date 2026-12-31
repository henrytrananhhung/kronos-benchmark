/**
 * The read-only monitoring of an application's Google Cloud resources. Official benchmarks on a Kronos with monitoring
 * need it (decision 108); trials and custom benchmarks do not. The backend judges all of it.
 */
export type ResourceType = 'CLOUD_RUN' | 'CLOUD_SQL' | 'REDIS' | 'KRONOS_VM';

/** Where the application runs. Only GOOGLE_CLOUD can be monitored; OUTSIDE needs an administrator's confirmation. */
export type Hosting = 'GOOGLE_CLOUD' | 'GOOGLE_CLOUD_UNSUPPORTED' | 'OUTSIDE_GOOGLE_CLOUD';

/** Whether an application takes part. WAITING: an administrator has to approve the project once. */
export type MonitoringStatus = 'NOT_SET_UP' | 'WAITING' | 'APPROVED';

export interface MonitoredResource {
  type: ResourceType;
  name: string;
  /** Only Cloud Run services and Redis instances have one here. */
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
  /** Null until whoever manages the application says it. */
  where: Hosting | null;
  /** What it runs on, only for GOOGLE_CLOUD_UNSUPPORTED. */
  platform: string | null;
  /** Resources of the project that do not serve this application. */
  notPart: MonitoredResource[];
  confirmedBy: string | null;
  confirmedAt: string | null;
  /** Whether the confirmation is for exactly the settings of now. */
  confirmed: boolean;
  outsideApprovedBy: string | null;
  outsideApprovedAt: string | null;
  /** Every kind that can be named: how far its monitoring is, and what to correct. */
  components: ComponentStatus[];
  /** Resources of a required kind that Google lists in the project, and that are neither named nor marked. */
  unnamed: MonitoredResource[];
  /** Why an official run cannot start now, in sentences. Empty when it can. */
  officialProblems: string[];
}

export interface ComponentStatus {
  type: ResourceType;
  /** Whether official benchmarks need it. */
  required: boolean;
  state: ComponentState;
  /** Sentences. For a kind that is not required they stop nothing. */
  problems: string[];
}

export type ComponentState =
  'NOT_CONFIGURED' | 'NOT_CHECKED' | 'READY' | 'ACCESS_DENIED' | 'MISCONFIGURED' | 'UNAVAILABLE';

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
  /** Whether the run counts as a complete official benchmark. Null while it is active. Never changes the verdict. */
  official: OfficialStatus | null;
}

export type OfficialRecord =
  | 'COMPLETE'
  | 'EVIDENCE_PENDING'
  | 'EVIDENCE_INCOMPLETE'
  | 'NOT_EXECUTED'
  | 'NOT_OFFICIAL'
  | 'NOT_ASSESSED';
export type EvidenceStatus =
  'COMPLETE' | 'PENDING' | 'INCOMPLETE' | 'NOT_REQUIRED' | 'NOT_ASSESSED';

export interface OfficialStatus {
  record: OfficialRecord;
  evidence: EvidenceStatus;
  /** Sentences without names of resources. */
  reasons: string[];
  /** When Kronos asks Google again for what is missing. */
  nextAttemptAt: string | null;
}

export const OFFICIAL_RECORDS: Record<OfficialRecord, string> = {
  COMPLETE: 'Complete official benchmark',
  EVIDENCE_PENDING: 'Official, infrastructure evidence pending',
  EVIDENCE_INCOMPLETE: 'Official, infrastructure evidence incomplete',
  NOT_EXECUTED: 'Not a complete official benchmark: not executed',
  NOT_OFFICIAL: 'Not official',
  NOT_ASSESSED: 'Official record not assessed',
};

export const EVIDENCE_STATUSES: Record<EvidenceStatus, string> = {
  COMPLETE: 'complete',
  PENDING: 'pending',
  INCOMPLETE: 'incomplete',
  NOT_REQUIRED: 'not required',
  NOT_ASSESSED: 'not assessed',
};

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
  /** Whether missing measurements of it change nothing in the official record of this run. */
  optional: boolean;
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
  /** Later moments at which exactly the same configuration was read again, such as between two executions. */
  readAgainAt: string[];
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

import { LoadTiming } from './monitoring.model';
import { OperationCounts, OperationMix, Preset, Verdict } from './run.model';

/** Content of result.json. The worker writes it, and nothing here is calculated again. */
export interface RunResult {
  schemaVersion: string;
  runId: string;
  /** The definition that judged this run. Missing means version 1, see decision 68. */
  benchmark?: { id: string; version: string };
  /** Without its address in a shared report. */
  application: { id: string; name: string; baseUrl?: string };
  /** Only in a report that somebody else shared: private details are left out. */
  shared?: boolean;
  preset: Preset;
  startedAt: string;
  finishedAt: string;
  verdict: Verdict;
  provisional: boolean;
  provisionalReasons: string[];
  cancelled: boolean;
  limits: {
    requestTimeoutMillis: number;
    settlementTimeoutSeconds: number;
    lossTolerancePercent: number;
  };
  executions: ExecutionResult[];
  problems: string[];
  /** The login check of older results. It never changed the verdict. Benchmarks no longer run it (decision 100). */
  conformance?: Conformance;
}

/**
 * Whether the test data is gone. Since decision 100 it is apart from the verdict, and the last execution keeps its data
 * until the user asks for the cleanup (retained). Older results have no retained flag.
 */
export interface CleanupResult {
  confirmed: boolean;
  detail: string;
  retained?: boolean;
}

export interface Conformance {
  status: Check['status'];
  checks: Check[];
  /** Null when nothing was sent. */
  cleanup: CleanupResult | null;
}

/** Parts that were not reached are null. */
export interface ExecutionResult {
  workload: Workload;
  /** Measured operations of each kind as planned. Missing in results written before Phase 4.2. */
  planned?: OperationCounts;
  /** Missing in a report that somebody else shared. */
  batchId?: string;
  verdict: Verdict;
  /**
   * Verdict of the business correctness checks alone (reservation, financial, reconciliation). Missing in results
   * written before benchmark definition version 3.
   */
  correctness?: Verdict;
  metrics: Metrics | null;
  matching: { reservations: Matches; deposits: Matches } | null;
  checks: Check[];
  preparation: { operations: number; planBytes: number; durationMillis: number } | null;
  generator: {
    k6ExitCode: number | null;
    peakCpuPercent: number | null;
    peakMemoryMegabytes: number | null;
    availableProcessors: number | null;
    /** Everything from here on is missing in results written before the infrastructure monitoring. */
    averageCpuPercent?: number;
    /** The whole computer, whoever used it. */
    machine?: {
      averageCpuPercent?: number;
      peakCpuPercent?: number;
      averageMemoryPercent?: number;
      peakMemoryPercent?: number;
    };
    network?: {
      receivedBytes: number;
      sentBytes: number;
      sentSegments: number;
      retransmittedSegments: number;
      failedConnections: number;
      peakConnections: number;
    };
    peakVUs?: number;
    /** Requests without a usable answer, by kind. Only the kinds that occurred. */
    transportErrors?: Partial<Record<TransportError, number>>;
  } | null;
  cleanup: CleanupResult | null;
  notes: string[];
  /** When the load ran, by the clock of Kronos. Missing in results written before the infrastructure monitoring. */
  timing?: LoadTiming | null;
}

/** Why a request got no usable answer at the network level. */
export type TransportError = 'DNS' | 'CONNECTION' | 'TLS' | 'TIMEOUT' | 'OTHER';

export interface Workload {
  id: string;
  type: 'RACE' | 'SUSTAINED';
  users: number;
  spaces: number;
  ratePerSecond?: number;
  durationSeconds?: number;
  warmUpSeconds: number;
  /** Operations per second during the warm-up. Missing in older results. */
  warmUpRatePerSecond?: number | null;
  preAllocatedVUs: number;
  maxVUs: number;
  /** Missing in results written before Phase 4.2: a race was reservations only, a constant load 70/20/10. */
  mix?: OperationMix;
}

export interface Metrics {
  scheduled: number;
  submitted: number;
  dropped: number;
  httpRequests: number;
  launchSpreadMillis: number | null;
  total: OperationMetrics;
  byOperation: Record<string, OperationMetrics>;
  series: Second[];
  /** Only when the application accepted requests for later. Missing in all other and in older results. */
  completion?: Completion;
}

/** When accepted work was finished, by the times in the audit. */
export interface Completion {
  total: CompletionPart;
  byOperation: Record<string, CompletionPart>;
  /** Null for a race. */
  openAtLoadEnd: number | null;
  /** Null for a short load, or when a completion time is missing. */
  backlogGrowthPerSecond: number | null;
  settled: boolean;
  settlementMillis: number | null;
  clockUncertaintyMillis: number | null;
}

export interface CompletionPart {
  accepted: number;
  completed: number;
  outstanding: number;
  withoutTime: number;
  latency: Latency;
  /** What became of the accepted operations. Missing in the first results with this part. */
  outcomes?: Partial<Record<Outcome, number>>;
  rejectionReasons?: Record<string, number>;
}

/** Milliseconds. Null without samples. */
export interface Latency {
  samples: number;
  min: number | null;
  p50: number | null;
  p95: number | null;
  p99: number | null;
  max: number | null;
  /** Average of all single measurements. Missing in results before benchmark definition version 3. */
  mean?: number | null;
}

export type Outcome =
  'SUCCESS' | 'REJECTED' | 'PENDING' | 'CAPACITY_ERROR' | 'TECHNICAL_ERROR' | 'UNKNOWN';

export interface OperationMetrics {
  submitted: number;
  outcomes: Record<Outcome, number>;
  rejectionReasons: Record<string, number>;
  latency: {
    samples: number;
    min: number;
    p50: number;
    p95: number;
    p99: number;
    max: number;
    /** Missing in results before benchmark definition version 3. */
    mean?: number | null;
  } | null;
  /**
   * How often each HTTP status was the direct answer of a request that was an error, such as { "404": 2 }. Missing without
   * an error, in results written before the status was counted, and in a report that somebody else shared.
   */
  errorStatuses?: Partial<Record<'CAPACITY_ERROR' | 'TECHNICAL_ERROR', Record<string, number>>>;
}

export interface Second {
  second: number;
  scheduled: number;
  submitted: number;
  completed: number;
  outstanding: number;
  errors: number;
  p50: number | null;
  p95: number | null;
  p99: number | null;
}

export interface Matches {
  BY_ID: number;
  BY_REQUEST: number;
  AMBIGUOUS: number;
  MISSING: number;
}

export type CheckGroup =
  'RESERVATION' | 'FINANCIAL' | 'RECONCILIATION' | 'PERFORMANCE' | 'CLEANUP' | 'AUTHENTICATION';

export interface Check {
  id: string;
  group: CheckGroup;
  /** REPORTED: shown, not judged, because its limit is only a proposal. Never changes the verdict. Since version 3. */
  status: Verdict | 'NOT_APPLICABLE' | 'NOT_VERIFIED' | 'REPORTED';
  description: string;
  expected: string;
  actual: string;
  evidence: 'OBSERVED' | 'PARTICIPANT_REPORTED' | 'BOTH' | 'NONE';
  offenders: string[];
  offenderCount: number;
  hint: string | null;
}

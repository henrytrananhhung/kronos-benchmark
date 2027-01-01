import {
  Check,
  ExecutionResult,
  Metrics,
  OperationMetrics,
  Outcome,
  RunResult,
  Second,
} from '../models/result.model';

type Generator = NonNullable<ExecutionResult['generator']>;

/** A passed check. Its ID names its group, such as "financial.price". For tests. */
export function checkOf(id: string, changes: Partial<Check> = {}): Check {
  return {
    id,
    group: id.split('.')[0].toUpperCase() as Check['group'],
    status: 'PASS',
    description: `Rule ${id}`,
    expected: `expected ${id}`,
    actual: `found ${id}`,
    evidence: 'BOTH',
    offenders: [],
    offenderCount: 0,
    hint: null,
    ...changes,
  };
}

/** The requests of one operation. All are successful without other outcomes. For tests. */
export function operationMetricsOf(
  submitted: number,
  outcomes: Partial<Record<Outcome, number>> = { SUCCESS: submitted },
  changes: Partial<OperationMetrics> = {},
): OperationMetrics {
  return {
    submitted,
    outcomes: {
      SUCCESS: 0,
      REJECTED: 0,
      PENDING: 0,
      CAPACITY_ERROR: 0,
      TECHNICAL_ERROR: 0,
      UNKNOWN: 0,
      ...outcomes,
    },
    rejectionReasons: {},
    latency: { samples: submitted, min: 1, p50: 5, p95: 20, p99: 30, max: 40, mean: 8 },
    ...changes,
  };
}

/** The seconds of a constant load of 10 requests per second. For tests. */
export function seriesOf(
  seconds: number,
  changes: (second: number) => Partial<Second> = () => ({}),
): Second[] {
  return Array.from({ length: seconds }, (_, second) => ({
    second,
    scheduled: 10,
    submitted: 10,
    completed: 10,
    outstanding: 0,
    errors: 0,
    p50: 5,
    p95: 20,
    p99: 30,
    ...changes(second),
  }));
}

/** 200 requests, all sent and answered, 60 of them refused for a business reason. For tests. */
export function metricsOf(changes: Partial<Metrics> = {}): Metrics {
  const refused = { rejectionReasons: { SPACE_TAKEN: 60 } };
  return {
    scheduled: 200,
    submitted: 200,
    dropped: 0,
    httpRequests: 200,
    launchSpreadMillis: null,
    total: operationMetricsOf(200, { SUCCESS: 140, REJECTED: 60 }, refused),
    byOperation: {
      reserve: operationMetricsOf(140, { SUCCESS: 80, REJECTED: 60 }, refused),
      spaces: operationMetricsOf(40),
      deposit: operationMetricsOf(20),
    },
    series: seriesOf(20),
    ...changes,
  };
}

/** A constant load of 20 seconds with a complete delivery and one passed check. For tests. */
export function executionOf(changes: Partial<ExecutionResult> = {}): ExecutionResult {
  return {
    workload: {
      id: 'sustained-1',
      type: 'SUSTAINED',
      users: 500,
      spaces: 80,
      ratePerSecond: 10,
      durationSeconds: 20,
      warmUpSeconds: 5,
      warmUpRatePerSecond: 10,
      preAllocatedVUs: 100,
      maxVUs: 400,
      mix: { reserve: 70, spaces: 20, deposit: 10 },
    },
    planned: { reserve: 140, spaces: 40, deposit: 20 },
    batchId: 'run-1-sustained-1',
    verdict: 'PASS',
    correctness: 'PASS',
    metrics: metricsOf(),
    matching: null,
    checks: [checkOf('reservation.unique-space')],
    preparation: null,
    generator: null,
    cleanup: { confirmed: true, detail: 'Nothing is left' },
    notes: [],
    ...changes,
  };
}

/** A race of 1,000 users for 80 spaces. For tests. */
export function raceOf(changes: Partial<ExecutionResult> = {}): ExecutionResult {
  const reserve = operationMetricsOf(
    1_000,
    { SUCCESS: 80, REJECTED: 920 },
    { rejectionReasons: { SPACE_TAKEN: 920 } },
  );
  return executionOf({
    workload: {
      id: 'race',
      type: 'RACE',
      users: 1_000,
      spaces: 80,
      warmUpSeconds: 5,
      preAllocatedVUs: 1_000,
      maxVUs: 1_000,
      mix: { reserve: 100, spaces: 0, deposit: 0 },
    },
    planned: { reserve: 1_000, spaces: 0, deposit: 0 },
    batchId: 'run-1-race',
    metrics: metricsOf({
      scheduled: 1_000,
      submitted: 1_000,
      httpRequests: 1_000,
      launchSpreadMillis: 212.6,
      total: reserve,
      byOperation: { reserve },
      series: seriesOf(1, () => ({ scheduled: 1_000, submitted: 1_000, completed: 1_000 })),
    }),
    ...changes,
  });
}

/** A load generator that had enough of everything. For tests. */
export function generatorOf(changes: Partial<Generator> = {}): Generator {
  return {
    k6ExitCode: 0,
    averageCpuPercent: 41,
    peakCpuPercent: 71.5,
    peakMemoryMegabytes: 640,
    availableProcessors: 6,
    machine: {
      averageCpuPercent: 30,
      peakCpuPercent: 55.5,
      averageMemoryPercent: 20,
      peakMemoryPercent: 21,
    },
    network: {
      receivedBytes: 5_000_000,
      sentBytes: 2_500_000,
      sentSegments: 1_000,
      retransmittedSegments: 5,
      failedConnections: 0,
      peakConnections: 12,
    },
    peakVUs: 120,
    transportErrors: {},
    ...changes,
  };
}

/** A passed official run with one constant load. For tests. */
export function resultOf(changes: Partial<RunResult> = {}): RunResult {
  return {
    schemaVersion: '1',
    runId: 'r1',
    application: { id: 'team-x', name: 'Team X', baseUrl: 'http://x' },
    preset: 'full',
    startedAt: '2026-12-16T10:00:00Z',
    finishedAt: '2026-12-16T10:10:00Z',
    verdict: 'PASS',
    provisional: false,
    provisionalReasons: [],
    cancelled: false,
    limits: {
      requestTimeoutMillis: 30_000,
      settlementTimeoutSeconds: 120,
      lossTolerancePercent: 1,
    },
    executions: [executionOf()],
    problems: [],
    ...changes,
  };
}

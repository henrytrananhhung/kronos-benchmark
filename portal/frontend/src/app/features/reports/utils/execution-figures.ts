import {
  OPERATIONS,
  operationsIn,
  operationTitle,
  REFUSAL_REASONS,
} from '~/shared/models/operations';
import {
  ExecutionResult,
  Matches,
  OperationMetrics,
  Second,
  Workload,
} from '~/shared/models/result.model';
import { OperationMix, Verdict } from '~/shared/models/run.model';
import { statusesOf } from '~/shared/utils/error-statuses';
import { errorCount } from '~/shared/utils/outcomes';
import { Delivery, deliveryOf, deliveryShare } from './delivery-share';

/*
 * The numbers of one workload as the report presents them: only what result.json holds, added up or divided, never judged.
 */

const HISTORICAL_MIX: OperationMix = { reserve: 70, spaces: 20, deposit: 10 };
const HISTORICAL_RACE_MIX: OperationMix = { reserve: 100, spaces: 0, deposit: 0 };
/** The opening of a constant load: the first block of 10 seconds, as in the delivery check of the worker. */
export const BLOCK_SECONDS = 10;

export function isRace({ type }: Workload): boolean {
  return type === 'RACE';
}

/** The mix of a workload. Results written before Phase 4.2 have none, and only one mix existed then. */
export function mixOf(workload: Workload): { value: OperationMix; recorded: boolean } {
  return {
    value: workload.mix ?? (isRace(workload) ? HISTORICAL_RACE_MIX : HISTORICAL_MIX),
    recorded: !!workload.mix,
  };
}

/** "70% reservations, 20% space reads, 10% deposits". What was not part of the workload is left out. */
export function mixInWords(mix: OperationMix): string {
  return operationsIn(mix)
    .filter(({ value }) => value !== 0)
    .map(({ value, counted }) => `${value}% ${counted}`)
    .join(', ');
}

/** What a reader compares first. Null: not recorded, or not part of this kind of workload. */
export interface KeyFigures {
  id: string;
  race: boolean;
  verdict: Verdict;
  correctness: Verdict | null;
  delivery: Delivery | null;
  /** Completed per second of the measured load. A race has no constant rate. */
  throughput: number | null;
  seconds: number | null;
  /** Between the first and the last request of a race, in milliseconds. */
  launchSpread: number | null;
  p50: number | null;
  p95: number | null;
  p99: number | null;
  /** p95 until accepted work was finished, by the audit. Null when nothing was accepted for later. */
  completionP95: number | null;
  /** Answers that were errors, and requests without an answer. Refusals for a business reason are neither. */
  errors: number | null;
  errorRate: number | null;
  noAnswer: number;
  /** How many of the errors came in the first 10 seconds. Null when the course of the load is not recorded. */
  openingErrors: number | null;
}

export function keyFigures(execution: ExecutionResult): KeyFigures {
  const { metrics, workload } = execution;
  const race = isRace(workload);
  const series = metrics?.series ?? [];
  const latency = metrics?.total.latency;
  const errors = metrics ? errorCount(metrics.total) : null;
  return {
    id: workload.id,
    race,
    verdict: execution.verdict,
    correctness: execution.correctness ?? null,
    delivery: deliveryOf(metrics),
    throughput:
      !race && series.length > 0 ? sum(series, (second) => second.completed) / series.length : null,
    seconds: race ? null : series.length || null,
    launchSpread: metrics?.launchSpreadMillis ?? null,
    p50: latency?.p50 ?? null,
    p95: latency?.p95 ?? null,
    p99: latency?.p99 ?? null,
    completionP95: metrics?.completion?.total.latency.p95 ?? null,
    errors,
    errorRate:
      metrics && errors !== null && metrics.submitted > 0
        ? (errors / metrics.submitted) * 100
        : null,
    noAnswer: metrics?.total.outcomes.UNKNOWN ?? 0,
    openingErrors:
      race || series.length <= BLOCK_SECONDS
        ? null
        : sum(series.slice(0, BLOCK_SECONDS), (second) => second.errors),
  };
}

/** One of the four counts of the load on its way from the plan to the business result. */
export interface LoadRow {
  label: string;
  count: number;
  /** Of the planned requests, in percent. */
  share: number | null;
  perSecond: number | null;
  meaning: string;
}

/** Planned, sent, completed and with a business result: four different counts, each with what it means. */
export function loadRows({ metrics, workload }: ExecutionResult): LoadRow[] {
  if (!metrics) {
    return [];
  }
  const { outcomes } = metrics.total;
  const seconds = isRace(workload) ? 0 : metrics.series.length || workload.durationSeconds || 0;
  const row = (label: string, count: number, meaning: string) => ({
    label,
    count,
    share: deliveryShare(count, metrics.scheduled),
    perSecond: seconds > 0 ? count / seconds : null,
    meaning,
  });
  return [
    row('Planned', metrics.scheduled, 'Requests of the measured load'),
    row('Sent', metrics.submitted, 'Requests that Kronos sent within the measured load'),
    row(
      'Completed',
      metrics.submitted - outcomes.UNKNOWN,
      'Requests with any response, also an error',
    ),
    row(
      'Business result',
      outcomes.SUCCESS + outcomes.REJECTED,
      'Successful, or refused for an expected reason such as “space taken”',
    ),
  ];
}

/**
 * Responses that came after the end of a constant load. They are completed requests, but not part of its throughput, so
 * the two numbers differ by them.
 */
export function lateResponses({ metrics, workload }: ExecutionResult): number {
  // Work that is finished later has a section of its own.
  if (!metrics || isRace(workload) || metrics.completion || metrics.series.length === 0) {
    return 0;
  }
  const { UNKNOWN: unanswered, PENDING: open } = metrics.total.outcomes;
  const duringLoad = sum(metrics.series, ({ completed }) => completed);
  return Math.max(0, metrics.submitted - unanswered - open - duringLoad);
}

/** What became of the requests of one operation. */
export interface OutcomeRow {
  label: string;
  /** All operations together. */
  overall: boolean;
  /** Null when the plan of each operation was not recorded. */
  planned: number | null;
  sent: number;
  successful: number;
  refused: number;
  errors: number;
  noAnswer: number;
  /** Accepted, and without a known end. */
  open: number;
  /** A share of 0% in the mix: this operation was not tested. */
  excluded: boolean;
}

export function outcomeRows({ metrics, planned, workload }: ExecutionResult): OutcomeRow[] {
  if (!metrics) {
    return [];
  }
  const row = (label: string, value: OperationMetrics | undefined, plan: number | null) => ({
    label,
    overall: false,
    planned: plan,
    sent: value?.submitted ?? 0,
    successful: value?.outcomes.SUCCESS ?? 0,
    refused: value?.outcomes.REJECTED ?? 0,
    errors: value ? value.outcomes.CAPACITY_ERROR + value.outcomes.TECHNICAL_ERROR : 0,
    noAnswer: value?.outcomes.UNKNOWN ?? 0,
    open: value?.outcomes.PENDING ?? 0,
    excluded: false,
  });
  const plans: Record<string, number> = planned ?? {};
  // An operation that only the numbers name is shown as well.
  const measured = Object.fromEntries(Object.keys(metrics.byOperation).map((name) => [name, 1]));
  const rows = operationsIn({ ...measured, ...mixOf(workload).value }).map(
    ({ name, plural, value }) => ({
      ...row(plural, metrics.byOperation[name], plans[name] ?? null),
      excluded: value === 0 && !metrics.byOperation[name]?.submitted,
    }),
  );
  return [...rows, { ...row('All', metrics.total, metrics.scheduled), overall: true }];
}

/** "space taken 185,105": why requests were refused, the most frequent reason first. */
export function refusalReasons({ metrics }: ExecutionResult): { label: string; count: number }[] {
  return Object.entries(metrics?.total.rejectionReasons ?? {})
    .sort(([, a], [, b]) => b - a)
    .map(([reason, count]) => ({
      label: REFUSAL_REASONS.find((known) => known.reason === reason)?.report ?? reason,
      count,
    }));
}

/** The errors of a workload by HTTP status. */
export interface ErrorDetails {
  rows: { label: string; statuses: { status: string; count: number; note: string }[] }[];
  /** False for a result from before the status was counted. */
  recorded: boolean;
  /** A report that somebody else shared has no batch ID, and leaves the statuses out as well. */
  shared: boolean;
  /** Accepted at first and reported as failed by the audit, so without a status of their own. */
  later: number;
}

/** The HTTP status of the responses that were errors. Null without such an error. */
export function errorDetails({ metrics, batchId }: ExecutionResult): ErrorDetails | null {
  if (!metrics) {
    return null;
  }
  const errors = metrics.total.outcomes.CAPACITY_ERROR + metrics.total.outcomes.TECHNICAL_ERROR;
  if (errors <= 0) {
    return null;
  }
  const found = (value: OperationMetrics) => [
    ...statusesOf(value, 'TECHNICAL_ERROR').map((entry) => ({ ...entry, note: '' })),
    ...statusesOf(value, 'CAPACITY_ERROR').map((entry) => ({ ...entry, note: ' (too much load)' })),
  ];
  return {
    rows: Object.entries(metrics.byOperation)
      .map(([name, value]) => ({ label: operationTitle(name), statuses: found(value) }))
      .filter(({ statuses }) => statuses.length > 0),
    recorded: metrics.total.errorStatuses !== undefined,
    shared: batchId === undefined,
    later: Math.max(0, errors - sum(found(metrics.total), ({ count }) => count)),
  };
}

export interface LatencyRow {
  label: string;
  overall: boolean;
  requests: number | null;
  mean: number | null;
  p50: number | null;
  p95: number | null;
  p99: number | null;
  max: number | null;
}

/**
 * The latency of each operation and of all together. The worker calculated each distribution, also the overall one, from
 * the single measurements; nothing is averaged here.
 */
export function latencyRows({ metrics }: ExecutionResult): LatencyRow[] {
  if (!metrics) {
    return [];
  }
  const row = (label: string, overall: boolean, { latency }: OperationMetrics) => ({
    label,
    overall,
    requests: latency?.samples ?? null,
    mean: latency?.mean ?? null,
    p50: latency?.p50 ?? null,
    p95: latency?.p95 ?? null,
    p99: latency?.p99 ?? null,
    max: latency?.max ?? null,
  });
  return [
    ...Object.entries(metrics.byOperation).map(([name, value]) =>
      row(operationTitle(name), false, value),
    ),
    row('All', true, metrics.total),
  ];
}

/** One block of the measured load, from the numbers of each second. Nothing is judged here. */
export interface Block {
  from: number;
  to: number;
  planned: number;
  sent: number;
  completed: number;
  errors: number;
  /** Sent of planned, in percent. Null when nothing was planned. */
  delivery: number | null;
  /** The highest of the values of single seconds, never a percentile of the block. */
  highestP95: number | null;
  highestP99: number | null;
  mostOpen: number;
}

export function blocksOf(series: Second[]): Block[] {
  const blocks: Block[] = [];
  for (let from = 0; from < series.length; from += BLOCK_SECONDS) {
    blocks.push(block(series.slice(from, from + BLOCK_SECONDS), from));
  }
  return blocks;
}

/** The opening block and the rest of the load, so that a slow start is neither hidden nor spread over the load. */
export function openingAndRest({ metrics, workload }: ExecutionResult): (Block & {
  label: string;
})[] {
  const series = metrics?.series ?? [];
  return isRace(workload) || series.length <= BLOCK_SECONDS
    ? []
    : [
        { label: 'Opening', ...block(series.slice(0, BLOCK_SECONDS), 0) },
        { label: 'Rest of the load', ...block(series.slice(BLOCK_SECONDS), BLOCK_SECONDS) },
      ];
}

/** The lowest delivery of a block of 10 seconds and of a single second. A local gap stays visible. */
export function lowestDelivery(series: Second[]) {
  const seconds = series
    .filter((second) => second.scheduled > 0)
    .map((second) => ({
      second: second.second,
      delivery: deliveryShare(second.submitted, second.scheduled)!,
    }));
  const blocks = blocksOf(series).filter(({ delivery }) => delivery !== null);
  return seconds.length === 0 || blocks.length === 0
    ? null
    : {
        second: seconds.reduce((low, next) => (next.delivery < low.delivery ? next : low)),
        block: blocks.reduce((low, next) => (next.delivery! < low.delivery! ? next : low)),
      };
}

/** Successful responses of an operation that stores something, beside how they were matched with the audit. */
export interface MatchRow {
  label: string;
  successes: number | null;
  byId: number;
  concluded: number;
  ambiguous: number;
  missing: number;
}

/**
 * Several responses can belong to one stored record, so the numbers may differ without breaking a rule. The matching is
 * named like the records that it counts, "reservations" and "deposits".
 */
export function matchRows({ metrics, matching }: ExecutionResult): MatchRow[] {
  const matches: Partial<Record<string, Matches>> = matching ?? {};
  return OPERATIONS.flatMap(({ name, plural, counted }) => {
    const match = matches[counted];
    return match
      ? [
          {
            label: plural,
            successes: metrics?.byOperation[name]?.outcomes.SUCCESS ?? null,
            byId: match.BY_ID,
            concluded: match.BY_REQUEST,
            ambiguous: match.AMBIGUOUS,
            missing: match.MISSING,
          },
        ]
      : [];
  });
}

function block(seconds: Second[], from: number): Block {
  const highest = (value: (second: Second) => number | null) => {
    const values = seconds.map(value).filter((found): found is number => found !== null);
    return values.length === 0 ? null : Math.max(...values);
  };
  const planned = sum(seconds, (second) => second.scheduled);
  const sent = sum(seconds, (second) => second.submitted);
  return {
    from,
    to: from + seconds.length,
    planned,
    sent,
    completed: sum(seconds, (second) => second.completed),
    errors: sum(seconds, (second) => second.errors),
    delivery: deliveryShare(sent, planned),
    highestP95: highest((second) => second.p95),
    highestP99: highest((second) => second.p99),
    mostOpen: Math.max(...seconds.map((second) => second.outstanding)),
  };
}

function sum<T>(values: T[], value: (one: T) => number): number {
  return values.reduce((total, one) => total + value(one), 0);
}

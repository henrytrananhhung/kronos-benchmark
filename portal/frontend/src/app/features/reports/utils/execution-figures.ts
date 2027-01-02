import {
  OPERATIONS,
  operationsIn,
  operationTitle,
  REFUSAL_REASONS,
} from '~/shared/models/operations';
import {
  ExecutionResult,
  Matches,
  Metrics,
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

/** Stands in the place of a latency that only requests without a response decide. */
export const NO_RESPONSE = 'No response';
/** In milliseconds. Null: not recorded. */
export type LatencyValue = number | typeof NO_RESPONSE | null;

/**
 * A latency as the report shows it. The measurements contain requests without a response: with 0 ms when no connection was
 * made, which no response ever takes, otherwise with the time until it broke or timed out. Where nothing else is behind a
 * value, it is no latency.
 */
function latencyOf(
  value: number | null | undefined,
  noAnswer: number,
  sent = Infinity,
): LatencyValue {
  return noAnswer > 0 && (value === 0 || noAnswer >= sent) ? NO_RESPONSE : (value ?? null);
}

/** One second of the load as the report shows it. */
export type LoadSecond = Omit<Second, 'p50' | 'p95' | 'p99'> &
  Record<'p50' | 'p95' | 'p99', LatencyValue>;

export function secondsOf(metrics: Metrics | null): LoadSecond[] {
  const noAnswer = metrics?.total.outcomes.UNKNOWN ?? 0;
  return (metrics?.series ?? []).map((second) => ({
    ...second,
    p50: latencyOf(second.p50, noAnswer),
    p95: latencyOf(second.p95, noAnswer),
    p99: latencyOf(second.p99, noAnswer),
  }));
}

/**
 * What the numbers of a second call "completed". They count every request that ended in it, also without a response, and
 * do not tell them apart. So they are called completed only when every request got a response.
 */
export function endedLabel(metrics: Metrics | null): string {
  if ((metrics?.total.outcomes.UNKNOWN ?? 0) > 0) {
    return 'Ended';
  }
  return metrics?.completion ? 'Finished' : 'Completed';
}

/**
 * How many requests were completed while a constant load ran, for its throughput. With requests that ended without a
 * response only the limits are known, because nobody recorded which of them ended before the load did.
 */
function completedDuringLoad({ series, submitted, total: { outcomes } }: Metrics): {
  least: number;
  most: number;
} {
  const ended = sum(series, ({ completed }) => completed);
  const { UNKNOWN: noAnswer, PENDING: open } = outcomes;
  if (noAnswer <= 0) {
    return { least: ended, most: ended };
  }
  const most = Math.min(ended, submitted - noAnswer - open);
  return { least: Math.min(most, Math.max(0, ended - noAnswer)), most };
}

/** What a reader compares first. Null: not recorded, or not part of this kind of workload. */
export interface KeyFigures {
  id: string;
  race: boolean;
  verdict: Verdict;
  correctness: Verdict | null;
  delivery: Delivery | null;
  /** Completed per second of the measured load: requests with a response. A race has no constant rate. */
  throughput: number | null;
  /** Whether it is only the lower limit, because some requests ended without a response. */
  atLeast: boolean;
  seconds: number | null;
  /** Between the first and the last request of a race, in milliseconds. */
  launchSpread: number | null;
  /** Until a request was answered. For work that is finished later, that is when it was accepted. */
  p50: LatencyValue;
  p95: LatencyValue;
  p99: LatencyValue;
  /** Whether the application accepted work to finish it after its response. */
  finishesLater: boolean;
  /** p95 from sending until accepted work was finished, by the audit. Null without such work, or without a usable time. */
  finishedP95: number | null;
  /** Error responses, and requests without a response. Expected refusals are neither. */
  errors: number | null;
  errorRate: number | null;
  errorResponses: number;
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
  const noAnswer = metrics?.total.outcomes.UNKNOWN ?? 0;
  const completed = !race && metrics && series.length > 0 ? completedDuringLoad(metrics) : null;
  return {
    id: workload.id,
    race,
    verdict: execution.verdict,
    correctness: execution.correctness ?? null,
    delivery: deliveryOf(metrics),
    throughput: completed && completed.least / series.length,
    atLeast: completed !== null && completed.least < completed.most,
    seconds: race ? null : series.length || null,
    launchSpread: metrics?.launchSpreadMillis ?? null,
    p50: latencyOf(latency?.p50, noAnswer, metrics?.submitted),
    p95: latencyOf(latency?.p95, noAnswer, metrics?.submitted),
    p99: latencyOf(latency?.p99, noAnswer, metrics?.submitted),
    finishesLater: !!metrics?.completion,
    finishedP95: metrics?.completion?.total.latency.p95 ?? null,
    errors,
    errorRate:
      metrics && errors !== null && metrics.submitted > 0
        ? (errors / metrics.submitted) * 100
        : null,
    errorResponses: (errors ?? 0) - noAnswer,
    noAnswer,
    openingErrors:
      race || series.length <= BLOCK_SECONDS
        ? null
        : sum(series.slice(0, BLOCK_SECONDS), (second) => second.errors),
  };
}

/** One of the counts of the load on its way from the plan to the business result. */
export interface LoadRow {
  label: string;
  count: number;
  /** Of the planned requests, in percent. */
  share: number | null;
  perSecond: number | null;
  meaning: string;
}

/** Planned, sent, without a response, completed and with a business result: each count with what it means. */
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
    row(
      'Sent',
      metrics.submitted,
      'Requests that Kronos attempted within the measured load, also when the connection failed',
    ),
    row(
      NO_RESPONSE,
      outcomes.UNKNOWN,
      'Failed or broken connection, or timeout. Whether the request reached the application is not known',
    ),
    row(
      'Completed',
      metrics.submitted - outcomes.UNKNOWN,
      'Requests with an HTTP response, also an error response',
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
 * the two numbers differ by them. Zero also when nobody can count them.
 */
export function lateResponses({ metrics, workload }: ExecutionResult): number {
  // Work that is finished later has a section of its own.
  if (!metrics || isRace(workload) || metrics.completion || metrics.series.length === 0) {
    return 0;
  }
  const { UNKNOWN: noAnswer, PENDING: open } = metrics.total.outcomes;
  const { least, most } = completedDuringLoad(metrics);
  return least < most ? 0 : Math.max(0, metrics.submitted - noAnswer - open - least);
}

/** A share of 0% in the mix, and nothing was sent: this operation was not tested. */
function isExcluded(name: string, { workload, metrics }: ExecutionResult): boolean {
  const mix: Record<string, number> = mixOf(workload).value;
  return mix[name] === 0 && !metrics?.byOperation[name]?.submitted;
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
  /** Error responses, and accepted work that failed later. */
  errors: number;
  noAnswer: number;
  /** Accepted, and without a known end. */
  open: number;
  /** See isExcluded. */
  excluded: boolean;
}

export function outcomeRows(execution: ExecutionResult): OutcomeRow[] {
  const { metrics, planned, workload } = execution;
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
  const rows = operationsIn({ ...measured, ...mixOf(workload).value }).map(({ name, plural }) => ({
    ...row(plural, metrics.byOperation[name], plans[name] ?? null),
    excluded: isExcluded(name, execution),
  }));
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
  mean: LatencyValue;
  p50: LatencyValue;
  p95: LatencyValue;
  p99: LatencyValue;
  max: LatencyValue;
}

/**
 * The latency of each operation and of all together. The worker calculated each distribution, also the overall one, from
 * the single measurements; nothing is averaged here.
 */
export function latencyRows({ metrics }: ExecutionResult): LatencyRow[] {
  if (!metrics) {
    return [];
  }
  const row = (label: string, overall: boolean, value: OperationMetrics) => {
    const { latency, outcomes, submitted } = value;
    const shown = (one: number | null | undefined) => latencyOf(one, outcomes.UNKNOWN, submitted);
    return {
      label,
      overall,
      requests: latency?.samples ?? null,
      mean: shown(latency?.mean),
      p50: shown(latency?.p50),
      p95: shown(latency?.p95),
      p99: shown(latency?.p99),
      max: shown(latency?.max),
    };
  };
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
  /** Requests that ended, see endedLabel. */
  completed: number;
  /** Error responses and requests without a response. */
  errors: number;
  /** Sent of planned, in percent. Null when nothing was planned. */
  delivery: number | null;
  /** The highest of the values of single seconds, never a percentile of the block. */
  highestP95: LatencyValue;
  highestP99: LatencyValue;
  mostOpen: number;
}

export function blocksOf(series: LoadSecond[]): Block[] {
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
  const series = secondsOf(metrics);
  return isRace(workload) || series.length <= BLOCK_SECONDS
    ? []
    : [
        { label: 'Opening', ...block(series.slice(0, BLOCK_SECONDS), 0) },
        { label: 'Rest of the load', ...block(series.slice(BLOCK_SECONDS), BLOCK_SECONDS) },
      ];
}

/** The lowest delivery of a block of 10 seconds and of a single second. A local gap stays visible. */
export function lowestDelivery(series: LoadSecond[]) {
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

/** An operation that stores something: its successful requests, and how they were matched with the audit. */
export interface MatchRow {
  label: string;
  /** In the measured load. Null when nobody recorded it. */
  successes: number | null;
  /** From here on in the whole test. */
  byId: number;
  concluded: number;
  ambiguous: number;
  missing: number;
  /** See isExcluded. Then there was nothing to match. */
  excluded: boolean;
}

/**
 * The successful requests are those of the measured load, as everywhere in the numbers. The worker compares every confirmed
 * one of the whole test with the audit, also one that was sent after the measured load, so the matching can count more without
 * breaking a rule. It is named like the records that it counts, "reservations" and "deposits".
 */
export function matchRows(execution: ExecutionResult): MatchRow[] {
  const { metrics, matching } = execution;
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
            excluded: isExcluded(name, execution),
          },
        ]
      : [];
  });
}

function block(seconds: LoadSecond[], from: number): Block {
  const highest = (value: (second: LoadSecond) => LatencyValue) => {
    const found = seconds.map(value);
    const values = found.filter((one) => typeof one === 'number');
    if (values.length > 0) {
      return Math.max(...values);
    }
    return found.includes(NO_RESPONSE) ? NO_RESPONSE : null;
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

import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { ApiError } from '~/core/services/api-error';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { Infrastructure } from '~/shared/models/monitoring.model';
import {
  ExecutionResult,
  Matches,
  OperationMetrics,
  Outcome,
  Second,
} from '~/shared/models/result.model';
import {
  OPERATIONS,
  operationsIn,
  operationTitle,
  REFUSAL_REASONS,
} from '~/shared/models/operations';
import { OperationMix } from '~/shared/models/run.model';
import { statusesOf } from '~/shared/utils/error-statuses';
import { whole } from '~/shared/utils/numbers';
import { changeInWords, signsInWords } from '~/shared/utils/signed';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { SignsInWordsPipe } from '~/features/reports/pipes/signs-in-words.pipe';
import { deliveryShare } from '~/features/reports/utils/delivery-share';
import { countsInWords, requirementRows, rowId } from '~/features/reports/utils/requirement-groups';
import { ChecksTableComponent } from '../checks-table/checks-table.component';
import { InfrastructureSectionComponent } from '../infrastructure-section/infrastructure-section.component';
import { TimeChartComponent } from '../time-chart/time-chart.component';

const HISTORICAL_MIX: OperationMix = { reserve: 70, spaces: 20, deposit: 10 };
const HISTORICAL_RACE_MIX: OperationMix = { reserve: 100, spaces: 0, deposit: 0 };
/** The check of the delivery of the load, written by the worker. */
const DELIVERY_CHECK = 'performance.load-delivered';
/** The check whose result names what the audit reported as stored. */
const AUDIT_CHECK = 'reconciliation.audit-complete';
/** The opening of a constant load: the first block of 10 seconds, as in the delivery check. */
const BLOCK_SECONDS = 10;

/** One block of the measured load, from the numbers of each second. Nothing is judged here. */
export interface Block {
  from: number;
  to: number;
  scheduled: number;
  submitted: number;
  completed: number;
  errors: number;
  /** Sent of planned, in percent. Null when nothing was planned. */
  delivery: number | null;
  /** The highest of the values of single seconds, never a percentile of the block. */
  highestP95: number | null;
  highestP99: number | null;
  mostOpen: number;
}

const OUTCOMES: { outcome: Outcome; label: string }[] = [
  { outcome: 'SUCCESS', label: 'Successful' },
  { outcome: 'REJECTED', label: 'Refused' },
  { outcome: 'PENDING', label: 'Accepted' },
  { outcome: 'CAPACITY_ERROR', label: 'Too much load' },
  { outcome: 'TECHNICAL_ERROR', label: 'Error' },
  { outcome: 'UNKNOWN', label: 'Unknown' },
];

/** One workload of a run, only with numbers from the result file. */
@Component({
  selector: 'kronos-execution-report',
  imports: [
    ChecksTableComponent,
    DatePipe,
    GuideLinkComponent,
    InfrastructureSectionComponent,
    MeasuredPipe,
    MessageComponent,
    NgTemplateOutlet,
    SignsInWordsPipe,
    StatusIndicatorComponent,
    TimeChartComponent,
  ],
  templateUrl: './execution-report.component.html',
  styleUrls: ['../../styles/report.scss', './execution-report.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ExecutionReportComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Evidence about the infrastructure, which arrives later than the result. Null until the portal has answered. */
  readonly infrastructure = input<Infrastructure | null>(null);
  readonly infrastructureProblem = input<ApiError | null>(null);
  /** The proposed loss tolerance of the run, in percent: a reference, not an approved limit. */
  readonly tolerance = input<number | null>(null);
  /** Whether an official preset ran, so that its load is what the project requires. */
  readonly official = input(false);
  readonly collectAgain = output<void>();

  private readonly measured = new MeasuredPipe();
  protected readonly changeInWords = changeInWords;
  protected readonly rowId = rowId;

  protected readonly functional = computed(() =>
    requirementRows(this.execution().checks, 'FUNCTIONAL'),
  );
  protected readonly load = computed(() => requirementRows(this.execution().checks, 'LOAD'));
  protected readonly evidence = computed(() =>
    requirementRows(this.execution().checks, 'EVIDENCE'),
  );

  /** Present when the application accepted requests and finished them later. */
  protected readonly completion = computed(() => this.execution().metrics?.completion ?? null);
  /** With the times of the audit, an operation that is still "accepted" is one that was never finished. */
  protected readonly outcomes = computed(() =>
    OUTCOMES.map((column) =>
      column.outcome === 'PENDING' && this.completion()
        ? { ...column, label: 'Not finished' }
        : column,
    ),
  );
  protected readonly finishedLater = computed(() => {
    const completion = this.completion();
    if (!completion) {
      return [];
    }
    const rows = Object.entries(completion.byOperation).map(([name, value]) => ({
      label: operationTitle(name),
      ...value,
    }));
    return rows.length > 1 ? [...rows, { label: 'All', ...completion.total }] : rows;
  });
  protected readonly race = computed(() => this.execution().workload.type === 'RACE');

  /** The mix of the workload. Results written before Phase 4.2 have none, and only one mix existed then. */
  protected readonly mix = computed(() => {
    const workload = this.execution().workload;
    const recorded = workload.mix ?? null;
    return {
      value: recorded ?? (this.race() ? HISTORICAL_RACE_MIX : HISTORICAL_MIX),
      recorded: recorded !== null,
    };
  });
  /** "70% reservations, 20% space reads, 10% deposits". */
  protected readonly mixInWords = computed(() =>
    operationsIn(this.mix().value)
      .map(({ value, counted }) => `${value}% ${counted}`)
      .join(', '),
  );
  /** Planned and sent operations of each kind. An operation with no planned share is outside the workload. */
  protected readonly delivery = computed(() => {
    const result = this.execution();
    const planned: Record<string, number> = result.planned ?? {};
    return operationsIn(this.mix().value).map(({ name, plural, value }) => ({
      label: plural,
      planned: planned[name] ?? null,
      sent: result.metrics ? (result.metrics.byOperation[name]?.submitted ?? 0) : null,
      excluded: value === 0,
    }));
  });
  /** How many checks have each status. Not applicable is counted apart, never as passed. */
  protected readonly checkCounts = computed(() => countsInWords(this.execution().checks));

  protected readonly operations = computed(() => {
    const metrics = this.execution().metrics;
    if (!metrics) {
      return [];
    }
    const rows = Object.entries(metrics.byOperation).map(([name, value]) => ({
      label: operationTitle(name),
      ...value,
    }));
    return rows.length > 1 ? [...rows, { label: 'All', ...metrics.total }] : rows;
  });
  protected readonly refusals = computed(() =>
    Object.entries(this.execution().metrics?.total.rejectionReasons ?? {})
      .sort(([, a], [, b]) => b - a)
      .map(([reason, count]) => ({
        label: REFUSAL_REASONS.find((known) => known.reason === reason)?.report ?? reason,
        count,
      })),
  );

  /**
   * The HTTP status of the answers that were errors. Null without such an error. Accepted work that failed later has no
   * status of its own, because the audit reported it.
   */
  protected readonly errorStatuses = computed(() => {
    const { metrics, batchId } = this.execution();
    if (!metrics) {
      return null;
    }
    const { CAPACITY_ERROR, TECHNICAL_ERROR } = metrics.total.outcomes;
    const errors = CAPACITY_ERROR + TECHNICAL_ERROR;
    if (errors <= 0) {
      return null;
    }
    const found = (value: OperationMetrics) => [
      ...statusesOf(value, 'TECHNICAL_ERROR').map((entry) => ({ ...entry, note: '' })),
      ...statusesOf(value, 'CAPACITY_ERROR').map((entry) => ({
        ...entry,
        note: ' (too much load)',
      })),
    ];
    const answered = found(metrics.total).reduce((sum, { count }) => sum + count, 0);
    return {
      rows: Object.entries(metrics.byOperation)
        .map(([name, value]) => ({ label: operationTitle(name), statuses: found(value) }))
        .filter(({ statuses }) => statuses.length > 0),
      recorded: metrics.total.errorStatuses !== undefined,
      // A report that somebody else shared has no batch ID, and leaves the statuses out as well.
      shared: batchId === undefined,
      later: Math.max(0, errors - answered),
    };
  });

  protected readonly series = computed(() => this.execution().metrics?.series ?? []);
  /** Second 0 of the charts: the start of the measured load, by the clock of Kronos. */
  protected readonly start = computed(() => this.execution().timing?.measuredFrom ?? null);
  /** Length of the measured load, for the shading and the tooltips of the charts. */
  protected readonly loadSeconds = computed(
    () => this.execution().workload.durationSeconds ?? this.series().length,
  );
  /** Target and actual throughput on one chart: the target is dashed. */
  protected readonly throughput = computed(() => [
    { label: 'Target (planned)', values: this.series().map((s) => s.scheduled), target: true },
    { label: 'Sent', values: this.series().map((s) => s.submitted) },
    {
      label: this.completion() ? 'Finished' : 'Answered',
      values: this.series().map((s) => s.completed),
    },
  ]);
  protected readonly latency = computed(() => [
    { label: '50% answered within', values: this.series().map((s) => s.p50) },
    { label: '95% answered within', values: this.series().map((s) => s.p95) },
    { label: '99% answered within', values: this.series().map((s) => s.p99) },
  ]);
  protected readonly backlog = computed(() => [
    { label: 'Open operations', values: this.series().map((s) => s.outstanding) },
  ]);

  /** What the audit reported as stored, in the words of the worker. */
  protected readonly stored = computed(
    () => this.execution().checks.find((check) => check.id === AUDIT_CHECK)?.actual ?? null,
  );
  /**
   * Successful answers of each operation that stores something, beside how they were matched with the audit. Several
   * answers can belong to one stored record, so the numbers may differ without breaking a rule.
   */
  protected readonly records = computed(() => {
    const { metrics, matching } = this.execution();
    if (!metrics || !matching) {
      return [];
    }
    // The matching is named like the records that it counts, "reservations" and "deposits".
    const matches: Partial<Record<string, Matches>> = matching;
    return OPERATIONS.filter(({ record, name }) => record && metrics.byOperation[name]).flatMap(
      ({ name, plural, counted }) => {
        const match = matches[counted];
        return match
          ? [
              {
                label: plural,
                successes: metrics.byOperation[name].outcomes.SUCCESS,
                byId: match.BY_ID,
                concluded: match.BY_REQUEST,
                ambiguous: match.AMBIGUOUS,
                missing: match.MISSING,
              },
            ]
          : [];
      },
    );
  });

  /** Counts from result.json, from the plan to the business answers. Nothing is judged here. */
  protected readonly counts = computed(() => {
    const metrics = this.execution().metrics;
    if (!metrics) {
      return null;
    }
    const outcomes = metrics.total.outcomes;
    const errors = outcomes.CAPACITY_ERROR + outcomes.TECHNICAL_ERROR + outcomes.UNKNOWN;
    const workload = this.execution().workload;
    // Per second of the measured time; a race has no constant rate.
    const answered = this.series().reduce((sum, second) => sum + second.completed, 0);
    const seconds = this.series().length || workload.durationSeconds || 0;
    const constant = !this.race() && seconds > 0 && this.series().length > 0;
    const last = this.series().at(-1);
    const mostOpen = this.series().reduce<Second | null>(
      (most, second) => (most === null || second.outstanding > most.outstanding ? second : most),
      null,
    );
    return {
      scheduled: metrics.scheduled,
      sent: metrics.submitted,
      dropped: metrics.dropped,
      delivery: deliveryShare(metrics.submitted, metrics.scheduled),
      received: metrics.submitted - outcomes.UNKNOWN,
      valid: outcomes.SUCCESS + outcomes.REJECTED,
      successes: outcomes.SUCCESS,
      refusals: outcomes.REJECTED,
      capacity: outcomes.CAPACITY_ERROR,
      technical: outcomes.TECHNICAL_ERROR,
      noAnswer: outcomes.UNKNOWN,
      open: outcomes.PENDING,
      errors,
      errorRate: metrics.submitted > 0 ? (errors / metrics.submitted) * 100 : null,
      target: constant ? (workload.ratePerSecond ?? null) : null,
      seconds: constant ? seconds : null,
      throughput: constant ? answered / seconds : null,
      openAtEnd: last?.outstanding ?? null,
      mostOpen: mostOpen && mostOpen.outstanding > 0 ? mostOpen : null,
    };
  });

  /** The load on its way from the plan to the business result: four different counts, each with what it means. */
  protected readonly loadRows = computed(() => {
    const count = this.counts();
    if (!count) {
      return [];
    }
    const row = (label: string, value: number, meaning: string, alert = false) => ({
      label,
      count: value,
      share: deliveryShare(value, count.scheduled),
      rate: count.seconds === null ? null : value / count.seconds,
      meaning,
      alert,
    });
    const shown = (value: number) => this.measured.transform(value);
    return [
      row('Scheduled', count.scheduled, 'planned by Kronos for the measured load'),
      row(
        'Delivered',
        count.sent,
        `requests that Kronos sent; ${shown(count.dropped)} dropped by Kronos`,
        count.dropped > 0 || count.sent < count.scheduled,
      ),
      row(
        'Completed',
        count.received,
        `requests with any answer, also an error; ${shown(count.noAnswer)} without one`,
        count.noAnswer > 0,
      ),
      row(
        'Business result',
        count.valid,
        `${shown(count.successes)} successful, ${shown(count.refusals)} expected refusals such as “space taken”`,
      ),
    ];
  });

  /** Sent of planned in each block of 10 seconds, from the numbers of each second. */
  protected readonly blocks = computed<Block[]>(() => {
    const series = this.series();
    const blocks: Block[] = [];
    for (let from = 0; from < series.length; from += BLOCK_SECONDS) {
      blocks.push(block(series.slice(from, from + BLOCK_SECONDS), from));
    }
    return blocks;
  });
  /** The opening block and the rest of the load, so that a slow start is neither hidden nor spread over the load. */
  protected readonly phases = computed(() => {
    const series = this.series();
    if (this.race() || series.length <= BLOCK_SECONDS) {
      return [];
    }
    return [
      { label: 'Opening', ...block(series.slice(0, BLOCK_SECONDS), 0) },
      { label: 'Rest of the load', ...block(series.slice(BLOCK_SECONDS), BLOCK_SECONDS) },
    ];
  });
  /** The lowest delivery of a single second and of a block of 10 seconds. A local gap stays visible. */
  protected readonly lowest = computed(() => {
    const seconds = this.series()
      .filter((second) => second.scheduled > 0)
      .map((second) => ({
        second: second.second,
        delivery: deliveryShare(second.submitted, second.scheduled)!,
      }));
    const blocks = this.blocks().filter((candidate) => candidate.delivery !== null);
    if (seconds.length === 0 || blocks.length === 0) {
      return null;
    }
    return {
      second: seconds.reduce((low, next) => (next.delivery < low.delivery ? next : low)),
      block: blocks.reduce((low, next) => (next.delivery! < low.delivery! ? next : low)),
    };
  });
  /** What the worker said about the delivery, with the blocks that fell short. */
  protected readonly deliveryCheck = computed(
    () => this.execution().checks.find((check) => check.id === DELIVERY_CHECK) ?? null,
  );

  /**
   * Answer times of each operation and of all business operations together. The worker calculated each distribution,
   * also the overall one, from the single measurements; nothing is averaged here.
   */
  protected readonly latencyRows = computed(() => {
    const metrics = this.execution().metrics;
    if (!metrics) {
      return [];
    }
    const row = (label: string, overall: boolean, value: (typeof metrics)['total']) => ({
      label,
      overall,
      requests: value.latency?.samples ?? null,
      mean: value.latency?.mean ?? null,
      p50: value.latency?.p50 ?? null,
      p95: value.latency?.p95 ?? null,
      p99: value.latency?.p99 ?? null,
      max: value.latency?.max ?? null,
    });
    return [
      ...Object.entries(metrics.byOperation).map(([name, value]) =>
        row(operationTitle(name), false, value),
      ),
      row('All business operations', true, metrics.total),
    ];
  });

  /**
   * What needs a look in the numbers. Stated, never judged; the verdict is the worker's. What failed or lacks evidence is
   * at the top of the page, and in the row of its requirement.
   */
  protected readonly attention = computed<string[]>(() => {
    const result = this.execution();
    const metrics = result.metrics;
    const list: string[] = [];
    if (metrics) {
      const outcomes = metrics.total.outcomes;
      if (metrics.dropped > 0) {
        list.push(
          `Kronos dropped ${whole(metrics.dropped)} planned operations. That is a limit of the load generator, not a fault of the application.`,
        );
      }
      if (outcomes.UNKNOWN > 0) {
        list.push(
          `${whole(outcomes.UNKNOWN)} requests got no answer: a timeout or a transport error. Kronos cannot tell whether they reached the application; the network, the load generator and the application are all possible causes.`,
        );
      }
      const answeredErrors = outcomes.CAPACITY_ERROR + outcomes.TECHNICAL_ERROR;
      if (answeredErrors > 0) {
        list.push(
          `${whole(answeredErrors)} requests were answered with an error (${whole(outcomes.CAPACITY_ERROR)} too much load, ${whole(outcomes.TECHNICAL_ERROR)} technical). No approved limit exists for errors, so they do not change the verdict.`,
        );
      }
      if (outcomes.PENDING > 0) {
        list.push(
          `${whole(outcomes.PENDING)} operations were accepted, but have no final outcome.`,
        );
      }
    }
    for (const check of result.checks) {
      if (check.status === 'REPORTED' && check.id === DELIVERY_CHECK) {
        // A known shortfall keeps the verdict, but the target was not reached and must stay visible.
        list.push(`Workload target not reached: ${signsInWords(check.actual)}`);
      }
    }
    return list;
  });

  /** How to read the numbers. Not findings, so they stay small. */
  protected readonly notes = computed<string[]>(() => {
    const result = this.execution();
    const metrics = result.metrics;
    const list: string[] = [];
    if (metrics) {
      if (metrics.launchSpreadMillis !== null && metrics.launchSpreadMillis >= 0) {
        list.push(
          `The race requests left within ${Math.round(metrics.launchSpreadMillis)} ms. The network may change their order on the way.`,
        );
      }
      list.push(
        'Answer times are measured by the load generator of Kronos, so they include the network and connection set-up, not only the application.',
      );
      if (metrics.completion) {
        list.push(
          'Times of work that was finished later come from the audit and are only as exact as its clocks.',
        );
      }
    }
    if (result.generator && result.generator.averageCpuPercent === undefined) {
      list.push(
        'Only the highest processor and memory use of the load generator is recorded, not its use over time.',
      );
    }
    return list;
  });

  protected readonly matches = computed(() => {
    const matching = this.execution().matching;
    return matching
      ? [
          { label: 'Reservations', ...matching.reservations },
          { label: 'Deposits', ...matching.deposits },
        ]
      : [];
  });
}

function block(seconds: Second[], from: number): Block {
  const sum = (value: (second: Second) => number) =>
    seconds.reduce((total, second) => total + value(second), 0);
  const highest = (value: (second: Second) => number | null) => {
    const values = seconds.map(value).filter((found): found is number => found !== null);
    return values.length === 0 ? null : Math.max(...values);
  };
  const scheduled = sum((second) => second.scheduled);
  const submitted = sum((second) => second.submitted);
  return {
    from,
    to: from + seconds.length,
    scheduled,
    submitted,
    completed: sum((second) => second.completed),
    errors: sum((second) => second.errors),
    delivery: deliveryShare(submitted, scheduled),
    highestP95: highest((second) => second.p95),
    highestP99: highest((second) => second.p99),
    mostOpen: Math.max(...seconds.map((second) => second.outstanding)),
  };
}

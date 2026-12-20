import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { ApiError } from '../../../../core/services/api-error';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { Infrastructure } from '../../../../shared/models/monitoring.model';
import { Check, ExecutionResult, Outcome } from '../../../../shared/models/result.model';
import { OPERATIONS, operationsIn, REFUSAL_REASONS } from '../../../../shared/models/operations';
import { OperationMix } from '../../../../shared/models/run.model';
import { ChecksTableComponent } from '../checks-table/checks-table.component';
import { InfrastructureSectionComponent } from '../infrastructure-section/infrastructure-section.component';
import { TimeChartComponent } from '../time-chart/time-chart.component';

const HISTORICAL_MIX: OperationMix = { reserve: 70, spaces: 20, deposit: 10 };
const HISTORICAL_RACE_MIX: OperationMix = { reserve: 100, spaces: 0, deposit: 0 };
const STATUS_WORDS = [
  { status: 'PASS', words: 'passed' },
  { status: 'FAIL', words: 'failed' },
  { status: 'INCOMPLETE', words: 'incomplete' },
  { status: 'INVALID', words: 'invalid' },
  { status: 'NOT_VERIFIED', words: 'not verified' },
  { status: 'REPORTED', words: 'reported, not judged' },
  { status: 'NOT_APPLICABLE', words: 'not applicable: not part of this workload, so not tested' },
];
/** The groups that judge whether the application stored the right things. Java assigns them. */
const BUSINESS_GROUPS: Check['group'][] = ['RESERVATION', 'FINANCIAL', 'RECONCILIATION'];

export interface Limitation {
  text: string;
  /** Needs a look: errors, missing answers, missing evidence, or load that Kronos did not deliver. */
  serious: boolean;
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
    DecimalPipe,
    InfrastructureSectionComponent,
    MessageComponent,
    StatusIndicatorComponent,
    TimeChartComponent,
  ],
  templateUrl: './execution-report.component.html',
  styleUrl: './execution-report.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ExecutionReportComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Evidence about the infrastructure, which arrives later than the result. Null until the portal has answered. */
  readonly infrastructure = input<Infrastructure | null>(null);
  readonly infrastructureProblem = input<ApiError | null>(null);
  readonly collectAgain = output<void>();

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
      label: OPERATIONS.find((operation) => operation.name === name)?.plural ?? name,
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
  protected readonly checkCounts = computed(() => {
    const counts = new Map<string, number>();
    for (const check of this.execution().checks) {
      counts.set(check.status, (counts.get(check.status) ?? 0) + 1);
    }
    return STATUS_WORDS.filter(({ status }) => counts.has(status)).map(({ status, words }) => ({
      status,
      text: `${counts.get(status)} ${words}`,
    }));
  });

  protected readonly findings = computed(() =>
    this.execution().checks.filter((check) =>
      ['FAIL', 'INCOMPLETE', 'INVALID'].includes(check.status),
    ),
  );
  protected readonly operations = computed(() => {
    const metrics = this.execution().metrics;
    if (!metrics) {
      return [];
    }
    const rows = Object.entries(metrics.byOperation).map(([name, value]) => ({
      // A name that this version does not know is shown as it is.
      label: OPERATIONS.find((operation) => operation.name === name)?.plural ?? name,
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

  protected readonly series = computed(() => this.execution().metrics?.series ?? []);
  protected readonly throughput = computed(() => [
    { label: 'Planned', values: this.series().map((s) => s.scheduled), target: true },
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

  /** Business correctness: what the application stored, judged by Java. */
  protected readonly businessChecks = computed(() =>
    this.execution().checks.filter((check) => BUSINESS_GROUPS.includes(check.group)),
  );
  /** Delivery of the load and handling of the requests. */
  protected readonly requestChecks = computed(() =>
    this.execution().checks.filter((check) => check.group === 'PERFORMANCE'),
  );

  /** Counts from result.json, from the plan to the business answers. Nothing is judged here. */
  protected readonly counts = computed(() => {
    const metrics = this.execution().metrics;
    if (!metrics) {
      return null;
    }
    const outcomes = metrics.total.outcomes;
    const errors = outcomes.CAPACITY_ERROR + outcomes.TECHNICAL_ERROR + outcomes.UNKNOWN;
    const workload = this.execution().workload;
    // Answers per second of the measured time; a race has no constant rate.
    const answered = this.series().reduce((sum, second) => sum + second.completed, 0);
    const seconds = this.series().length || workload.durationSeconds || 0;
    return {
      scheduled: metrics.scheduled,
      sent: metrics.submitted,
      dropped: metrics.dropped,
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
      throughput:
        !this.race() && seconds > 0 && this.series().length > 0 ? answered / seconds : null,
    };
  });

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
        row(OPERATIONS.find((operation) => operation.name === name)?.plural ?? name, false, value),
      ),
      row('All business operations', true, metrics.total),
    ];
  });

  /** What limits the measurement, and what needs a separate look. Stated, never judged. */
  protected readonly limitations = computed<Limitation[]>(() => {
    const result = this.execution();
    const metrics = result.metrics;
    const list: Limitation[] = [];
    if (metrics) {
      const outcomes = metrics.total.outcomes;
      if (metrics.dropped > 0) {
        list.push({
          serious: true,
          text: `Kronos dropped ${metrics.dropped} planned operations. That is a failure of the load generator, not of your application.`,
        });
      }
      if (outcomes.UNKNOWN > 0) {
        list.push({
          serious: true,
          text: `${outcomes.UNKNOWN} requests got no answer: a timeout or a transport error. Kronos cannot tell whether they reached your application. The network, the load generator or the application may be the cause; this needs a separate look at the network and the application's logs.`,
        });
      }
      const answeredErrors = outcomes.CAPACITY_ERROR + outcomes.TECHNICAL_ERROR;
      if (answeredErrors > 0) {
        list.push({
          serious: true,
          text: `${answeredErrors} requests were answered with an error (${outcomes.CAPACITY_ERROR} too much load, ${outcomes.TECHNICAL_ERROR} technical). No approved limit exists for errors, so they do not change the verdict.`,
        });
      }
      if (outcomes.PENDING > 0) {
        list.push({
          serious: true,
          text: `${outcomes.PENDING} operations were accepted, but have no final outcome.`,
        });
      }
      if (metrics.launchSpreadMillis !== null) {
        list.push({
          serious: false,
          text: `The race requests left within ${Math.round(metrics.launchSpreadMillis)} ms. The network may change their order on the way.`,
        });
      }
      list.push({
        serious: false,
        text: 'Answer times are measured by the load generator of Kronos, so they include the network and connection set-up, not only your application.',
      });
      if (metrics.completion) {
        list.push({
          serious: false,
          text: 'Times of work that was finished later come from your audit and are only as exact as its clocks.',
        });
      }
    }
    if (result.generator && result.generator.averageCpuPercent === undefined) {
      list.push({
        serious: false,
        text: 'Only the highest processor and memory use of the load generator is recorded, not its use over time.',
      });
    }
    for (const check of result.checks) {
      if (check.status === 'INCOMPLETE') {
        list.push({ serious: true, text: `${check.description}: ${check.actual}` });
      } else if (check.status === 'REPORTED' || check.status === 'NOT_VERIFIED') {
        list.push({ serious: false, text: `${check.description}: ${check.actual}` });
      }
    }
    return list;
  });
  protected readonly serious = computed(() => this.limitations().some(({ serious }) => serious));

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

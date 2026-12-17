import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { ExecutionResult, Outcome } from '../../../../shared/models/result.model';
import { OPERATIONS, operationsIn, REFUSAL_REASONS } from '../../../../shared/models/operations';
import { OperationMix } from '../../../../shared/models/run.model';
import { ChecksTableComponent } from '../checks-table/checks-table.component';
import { TimeChartComponent } from '../time-chart/time-chart.component';

const HISTORICAL_MIX: OperationMix = { reserve: 70, spaces: 20, deposit: 10 };
const HISTORICAL_RACE_MIX: OperationMix = { reserve: 100, spaces: 0, deposit: 0 };
const STATUS_WORDS = [
  { status: 'PASS', words: 'passed' },
  { status: 'FAIL', words: 'failed' },
  { status: 'INCOMPLETE', words: 'incomplete' },
  { status: 'INVALID', words: 'invalid' },
  { status: 'NOT_VERIFIED', words: 'not verified' },
  { status: 'NOT_APPLICABLE', words: 'not applicable: not part of this workload, so not tested' },
];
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
  imports: [ChecksTableComponent, DecimalPipe, StatusIndicatorComponent, TimeChartComponent],
  templateUrl: './execution-report.component.html',
  styleUrl: './execution-report.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ExecutionReportComponent {
  readonly execution = input.required<ExecutionResult>();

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

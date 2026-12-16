import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { ExecutionResult, Outcome } from '../../../../shared/models/result.model';
import { ChecksTableComponent } from '../checks-table/checks-table.component';
import { TimeChartComponent } from '../time-chart/time-chart.component';

const OPERATIONS: Record<string, string> = {
  reserve: 'Reservations',
  spaces: 'Reading spaces',
  deposit: 'Deposits',
};
const REASONS: Record<string, string> = {
  SPACE_TAKEN: 'space taken',
  ALREADY_HAS_SPACE: 'already has a space',
  INSUFFICIENT_BALANCE: 'not enough money',
  BOOKING_CLOSED: 'booking closed',
  OTHER: 'other reason',
};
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

  protected readonly outcomes = OUTCOMES;
  protected readonly race = computed(() => this.execution().workload.type === 'RACE');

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
      label: OPERATIONS[name] ?? name,
      ...value,
    }));
    return rows.length > 1 ? [...rows, { label: 'All', ...metrics.total }] : rows;
  });
  protected readonly refusals = computed(() =>
    Object.entries(this.execution().metrics?.total.rejectionReasons ?? {})
      .sort(([, a], [, b]) => b - a)
      .map(([reason, count]) => ({ label: REASONS[reason] ?? reason, count })),
  );

  protected readonly series = computed(() => this.execution().metrics?.series ?? []);
  protected readonly throughput = computed(() => [
    { label: 'Planned', values: this.series().map((s) => s.scheduled), target: true },
    { label: 'Sent', values: this.series().map((s) => s.submitted) },
    { label: 'Answered', values: this.series().map((s) => s.completed) },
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

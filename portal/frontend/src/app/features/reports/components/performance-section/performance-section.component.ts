import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { operationTitle } from '~/shared/models/operations';
import { ExecutionResult } from '~/shared/models/result.model';
import { changeInWords } from '~/shared/utils/signed';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import {
  BLOCK_SECONDS,
  errorDetails,
  isRace,
  latencyRows,
  LatencyValue,
  NO_RESPONSE,
  openingAndRest,
  outcomeRows,
  refusalReasons,
  secondsOf,
} from '~/features/reports/utils/execution-figures';
import { ChartView } from '~/features/reports/utils/infrastructure-view';
import { ChartListComponent } from '../chart-list/chart-list.component';

/** A gap in the line: a second without any response has no latency. */
function point(value: LatencyValue): number | null {
  return value === NO_RESPONSE ? null : value;
}

/** How the application responded during one workload: outcomes, latency and the opening. Measured by Kronos, not judged. */
@Component({
  selector: 'kronos-performance-section',
  imports: [ChartListComponent, GuideLinkComponent, MeasuredPipe],
  templateUrl: './performance-section.component.html',
  styleUrls: ['../../styles/report.scss', './performance-section.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class PerformanceSectionComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Whether it says what the section shows. Once is enough in a report with several workloads. */
  readonly explained = input(true);

  protected readonly openingSeconds = BLOCK_SECONDS;
  protected readonly changeInWords = changeInWords;
  protected readonly outcomes = computed(() => outcomeRows(this.execution()));
  protected readonly total = computed(() => this.outcomes().at(-1) ?? null);
  protected readonly refusals = computed(() => refusalReasons(this.execution()));
  protected readonly errors = computed(() => errorDetails(this.execution()));
  protected readonly latency = computed(() => latencyRows(this.execution()));
  protected readonly phases = computed(() => openingAndRest(this.execution()));
  /** "255,002 of 255,000" needs an explanation. */
  protected readonly crossing = computed(() =>
    this.phases().some(({ planned, sent }) => sent > planned),
  );

  /** Present when the application accepted requests and finished them later. */
  protected readonly completion = computed(() => this.execution().metrics?.completion ?? null);
  protected readonly finishedLater = computed(() => {
    const completion = this.completion();
    return completion
      ? [
          ...Object.entries(completion.byOperation).map(([name, value]) => ({
            label: operationTitle(name),
            ...value,
          })),
          { label: 'All', ...completion.total },
        ]
      : [];
  });

  private readonly series = computed(() => secondsOf(this.execution().metrics));
  protected readonly loadSeconds = computed(
    () => this.execution().workload.durationSeconds ?? this.series().length,
  );
  protected readonly charts = computed<ChartView[]>(() => {
    const { workload } = this.execution();
    const series = this.series();
    if (isRace(workload) || series.length === 0) {
      return [];
    }
    const open = series.map(({ outstanding }) => outstanding);
    // Work that is finished later stays open without keeping a virtual user busy.
    const beyond = !this.completion() && Math.max(...open) > workload.preAllocatedVUs;
    return [
      {
        title: this.completion()
          ? 'Latency per second, until answered or accepted'
          : 'Latency per second',
        unit: 'ms',
        logarithmic: true,
        lines: [
          { label: 'p50', values: series.map(({ p50 }) => point(p50)) },
          { label: 'p95', values: series.map(({ p95 }) => point(p95)) },
          { label: 'p99', values: series.map(({ p99 }) => point(p99)) },
        ],
      },
      {
        title: 'Open operations at the end of each second',
        unit: 'operations',
        lines: [
          { label: 'Open operations', values: open },
          ...(beyond
            ? [
                {
                  label: 'Virtual users prepared by Kronos',
                  target: true,
                  values: open.map(() => workload.preAllocatedVUs),
                },
              ]
            : []),
        ],
      },
    ];
  });
}

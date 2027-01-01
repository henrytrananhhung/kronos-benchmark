import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Infrastructure } from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { SignsInWordsPipe } from '~/features/reports/pipes/signs-in-words.pipe';
import {
  ChartView,
  comparisonCharts,
  infrastructureView,
  resourceChart,
} from '~/features/reports/utils/infrastructure-view';
import {
  clockTime,
  elapsedTime,
  partlyInside,
  phaseOf,
  PHASES,
  timeZoneAt,
} from '~/features/reports/utils/report-time';
import { SAMPLE_SECONDS } from '~/features/reports/utils/resource-metrics';
import { ChartListComponent } from '../chart-list/chart-list.component';

const MOMENTS = {
  BEFORE_LOAD: 'Before the load',
  DURING_LOAD: 'During the load',
  AFTER_LOAD: 'After the load',
};
const RESPONSES = [
  { id: 'answers2xx', label: 'HTTP 2xx', colour: 2 },
  { id: 'answers3xx', label: 'HTTP 3xx', colour: 3 },
  { id: 'answers4xx', label: 'HTTP 4xx', colour: 1 },
  { id: 'answers5xx', label: 'HTTP 5xx', colour: 4 },
];
const LATENCY = [
  { id: 'latencyP50', label: 'p50 (est.)', colour: 0 },
  { id: 'latencyP95', label: 'p95 (est.)', colour: 1 },
  { id: 'latencyP99', label: 'p99 (est.)', colour: 2 },
];

/** A table with more minutes is wider than a page, and paper has no scroll bar. */
const MOST_MINUTES = 9;

/** Every measurement, every minute and every configuration of the monitored resources during one workload. */
@Component({
  selector: 'kronos-infrastructure-details',
  imports: [ChartListComponent, DatePipe, SignsInWordsPipe],
  templateUrl: './infrastructure-details.component.html',
  styleUrls: ['../../styles/report.scss', './infrastructure-details.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class InfrastructureDetailsComponent {
  readonly execution = input.required<ExecutionResult>();
  readonly infrastructure = input.required<Infrastructure>();
  /** Whether it has the configuration and how to read the values: they are the same for every workload of a run. */
  readonly explained = input(true);

  protected readonly moments = MOMENTS;
  protected readonly sampleSeconds = SAMPLE_SECONDS;
  protected readonly view = computed(() =>
    infrastructureView(this.execution(), this.infrastructure()),
  );

  protected readonly charts = computed<ChartView[]>(() => {
    const { resources } = this.view();
    return [
      ...comparisonCharts(resources, 'Memory utilization', '%', 'memory'),
      ...resources.flatMap((resource) => [
        resourceChart(resource, `HTTP responses: ${resource.title}`, 'req/s', RESPONSES),
        {
          ...resourceChart(resource, `Request latency: ${resource.title}`, 'ms', LATENCY),
          logarithmic: true,
        },
      ]),
      ...comparisonCharts(resources, 'Disk writes', 'IOPS', 'diskWrites'),
      ...comparisonCharts(resources, 'Disk write throughput', 'MB/s', 'diskWritten'),
    ].filter(({ lines }) => lines.length > 0);
  });

  /** Which minutes stand in which table: all in one, or about the same number in each of several. */
  protected tables(count: number): { from: number; to: number }[] {
    const tables = Math.ceil(count / MOST_MINUTES);
    const size = Math.ceil(count / tables);
    return Array.from({ length: tables }, (_, index) => ({
      from: index * size,
      to: Math.min((index + 1) * size, count),
    }));
  }

  /**
   * The minutes of a resource as they stand above a column: when they were, and where they lie. The average covers only
   * the minutes completely inside the load, so the others are told apart.
   */
  protected minutes(seconds: number[]): { name: string; phase: string }[] {
    const { start, load, range } = this.view();
    const half = SAMPLE_SECONDS / 2;
    return seconds.map((second) => ({
      name: start
        ? clockTime(Date.parse(start), second - half, SAMPLE_SECONDS)
        : elapsedTime(second - half - range.from),
      phase:
        PHASES[phaseOf(second, load, SAMPLE_SECONDS)] +
        (partlyInside(second, load, SAMPLE_SECONDS) ? ', partly' : ''),
    }));
  }

  protected readonly minuteTitle = computed(() => {
    const { start } = this.view();
    return start ? `Start of the minute (${timeZoneAt(start)})` : 'Start of the minute, elapsed';
  });
  /** Whether nobody monitors Redis. It is optional, and only who knows the application can say whether it has a cache. */
  protected readonly withoutRedis = computed(() =>
    this.view().resources.every(({ type }) => type !== 'REDIS'),
  );
  /** The configuration of some resource was only read after the load, so it may have been another one then. */
  protected readonly readLate = computed(() =>
    this.view().resources.some(({ configurations }) => configurations[0]?.moment === 'AFTER_LOAD'),
  );
  protected readonly withLatency = computed(() =>
    this.view().resources.some(({ latency }) => latency.length > 0),
  );
}

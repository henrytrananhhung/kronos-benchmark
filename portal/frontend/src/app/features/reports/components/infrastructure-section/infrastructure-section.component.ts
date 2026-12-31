import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ApiError } from '~/core/services/api-error';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import {
  GeneratorSample,
  Infrastructure,
  InfrastructureStatus,
  MISSING_REASONS,
} from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { SignsInWordsPipe } from '~/features/reports/pipes/signs-in-words.pipe';
import { generatorConclusion, transportErrors } from '~/features/reports/utils/load-generator';
import {
  amount,
  answersByPhase,
  line,
  MetricRow,
  minuteWindow,
  resourceView,
  ResourceView,
  SAMPLE_SECONDS,
} from '~/features/reports/utils/resource-metrics';
import {
  ChartLine,
  clockTime,
  secondLabel,
  TimeChartComponent,
} from '../time-chart/time-chart.component';

const MEGABYTE = 1_000_000;
/** Instances show the scaling; the others whether a resource was near its limit. */
const HIGHLIGHTS = ['instances', 'cpu', 'memory', 'connections', 'clients'];

const STATES: Record<InfrastructureStatus, { symbol: string; label: string; text: string }> = {
  OFF: {
    symbol: 'NOT_APPLICABLE',
    label: 'Not offered here',
    text: 'This Kronos does not read measurements from Google Cloud.',
  },
  NOT_RECORDED: {
    symbol: 'NOT_APPLICABLE',
    label: 'Not recorded',
    text: 'No measurements of the Google Cloud resources exist for this run.',
  },
  NOT_SET_UP: {
    symbol: 'NOT_APPLICABLE',
    label: 'Not set up',
    text: 'The owner of the application can name its Cloud Run services and Cloud SQL instances under My App → Manage → Infrastructure monitoring. That counts for the next run. Official benchmarks on a Kronos with monitoring need both; trials and custom benchmarks do not. Memorystore for Redis is always optional.',
  },
  NOT_APPROVED: {
    symbol: 'NOT_APPLICABLE',
    label: 'Not approved',
    text: 'When the run started, no administrator had approved the Google Cloud project yet.',
  },
  WITHDRAWN: {
    symbol: 'NOT_APPLICABLE',
    label: 'Stopped',
    text: 'The monitoring was turned off or its approval was withdrawn before everything was collected.',
  },
  WAITING: {
    symbol: 'WAITING',
    label: 'Waiting for the end of the run',
    text: 'Google publishes its measurements some minutes after the load.',
  },
  NO_LOAD: {
    symbol: 'NOT_APPLICABLE',
    label: 'No load times recorded',
    text: 'Without them, Kronos cannot tell which measurements belong to this run.',
  },
  PENDING: {
    symbol: 'WAITING',
    label: 'Pending',
    text: 'Google publishes its measurements some minutes after the load. The result above is final and does not wait for them.',
  },
  COLLECTED: { symbol: 'OK', label: 'Collected', text: '' },
  PARTIAL: {
    symbol: 'INCOMPLETE',
    label: 'Partly collected',
    text: 'Some measurements are missing. Each one says why.',
  },
  UNAVAILABLE: {
    symbol: 'INCOMPLETE',
    label: 'Not available',
    text: 'Google gave no usable measurement.',
  },
};

const CONCLUSIONS = {
  SIGNS: { kind: 'warning', heading: 'Signs of a limit on the side of Kronos' },
  UNCLEAR: { kind: 'info', heading: 'It cannot be said whether Kronos was a limit' },
  NONE: {
    kind: 'info',
    heading: 'No sign of a limit on the side of Kronos, which does not prove that there was none',
  },
  NOT_RECORDED: { kind: 'info', heading: 'Nothing is recorded about the load generator' },
} as const;

interface ChartView {
  title: string;
  unit: string;
  lines: ChartLine[];
  logarithmic?: boolean;
}

/**
 * What the infrastructure of the application and of Kronos did during one workload. Evidence only: nothing here is
 * judged, and a missing value always says why it is missing.
 */
@Component({
  selector: 'kronos-infrastructure-section',
  imports: [
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
    MeasuredPipe,
    MessageComponent,
    NgTemplateOutlet,
    SignsInWordsPipe,
    StatusIndicatorComponent,
    TimeChartComponent,
  ],
  templateUrl: './infrastructure-section.component.html',
  styleUrls: ['../../styles/report.scss', './infrastructure-section.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class InfrastructureSectionComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Null until the portal has answered. */
  readonly infrastructure = input<Infrastructure | null>(null);
  readonly problem = input<ApiError | null>(null);
  readonly collectAgain = output<void>();

  protected readonly state = computed(() => {
    const infrastructure = this.infrastructure();
    return infrastructure ? STATES[infrastructure.status] : null;
  });
  protected readonly race = computed(() => this.execution().workload.type === 'RACE');

  private readonly recorded = computed(
    () =>
      this.infrastructure()?.executions.find(({ id }) => id === this.execution().workload.id) ??
      null,
  );
  /** Length of the measured load in seconds. Zero when it is not known, so that only its start is marked. */
  protected readonly load = computed(() => {
    const timing = this.recorded()?.timing;
    return timing?.measuredFrom && timing.measuredTo
      ? (Date.parse(timing.measuredTo) - Date.parse(timing.measuredFrom)) / 1_000
      : 0;
  });
  protected readonly timing = computed(() => this.recorded()?.timing ?? null);
  /** Second 0 of all charts here: the start of the measured load, by the clock of Kronos. */
  protected readonly start = computed(() => {
    const timing = this.timing();
    return timing?.measuredFrom ?? timing?.loadStartedAt ?? null;
  });
  protected readonly sampleSeconds = SAMPLE_SECONDS;

  protected readonly resources = computed<ResourceView[]>(() =>
    (this.infrastructure()?.resources ?? []).map((resource) =>
      resourceView(resource, this.execution().workload.id),
    ),
  );
  /** The computer of Kronos as Google sees it. */
  protected readonly kronos = computed(() => {
    const kronos = this.infrastructure()?.kronos;
    return kronos ? resourceView(kronos, this.execution().workload.id) : null;
  });

  /** Nothing of Google's measurements is known before the collection. */
  protected readonly kronosRows = computed(() => {
    const kronos = this.kronos();
    return kronos ? kronos.main.concat(kronos.details) : [];
  });

  /**
   * The same time axis for every chart of Google and of the load generator in this workload, so that they line up:
   * second 0 is the start of the measured load, and the minutes before and after it stay visible.
   */
  protected readonly range = computed(() => {
    const seconds = [
      ...this.resources().flatMap((resource) => resource.seconds),
      ...this.samples().map(({ second }) => second),
    ];
    return { from: Math.min(0, ...seconds), to: Math.max(this.load(), 1, ...seconds) };
  });
  /** Which minutes the averages use, and which the highest minute may come from. */
  protected readonly minutes = computed(() =>
    minuteWindow(
      [...new Set(this.resources().flatMap((resource) => resource.seconds))].sort((a, b) => a - b),
      this.load(),
    ),
  );
  /** "the 2 full minutes inside the measured load (08:10:00 to 08:12:00)", or null without any. */
  protected readonly fullMinutes = computed(() => {
    const full = this.minutes().full;
    if (full.length === 0) {
      return null;
    }
    const words = `the ${full.length} full ${full.length === 1 ? 'minute' : 'minutes'} inside the measured load`;
    const start = this.start();
    if (!start) {
      return words;
    }
    const from = Date.parse(start);
    const half = SAMPLE_SECONDS / 2;
    const first = clockTime(from, full[0] - half, SAMPLE_SECONDS);
    return `${words} (${first} to ${clockTime(from, full.at(-1)! + half, SAMPLE_SECONDS)})`;
  });
  protected readonly moments = {
    BEFORE_LOAD: 'before the load',
    DURING_LOAD: 'during the load',
    AFTER_LOAD: 'after the load',
  };
  /** The charts that a reader needs to see the behaviour of the resources. They stay open. */
  protected readonly charts = computed<ChartView[]>(() =>
    [
      this.chart('Instances, active and idle', 'instances', 'instances'),
      this.chart('Concurrent requests per instance, mean', 'requests', 'concurrency'),
      this.chart('CPU, mean of the instances', '%', 'cpu'),
      this.chart('Memory, mean of the instances', '%', 'memory'),
      ...this.resources().map((resource) => ({
        title: `Requests by answer: ${resource.title}`,
        unit: 'requests/s',
        lines: ['2xx', '3xx', '4xx', '5xx'].flatMap((name, index) =>
          line(this.metric(resource, `answers${name}`), name, index),
        ),
      })),
      ...this.resources().map((resource) => ({
        title: `Latency measured by Cloud Run: ${resource.title}`,
        unit: 'ms',
        logarithmic: true,
        lines: ['50', '95', '99'].flatMap((share, index) =>
          line(this.metric(resource, `latencyP${share}`), `p${share}`, index),
        ),
      })),
      this.chart('Database connections', 'connections', 'connections'),
    ].filter(({ lines }) => lines.length > 0),
  );
  protected readonly detailCharts = computed<ChartView[]>(() =>
    [
      this.chart('Disk, write operations', 'operations/s', 'diskWrites'),
      this.chart('Disk, written', 'MB/s', 'diskWritten'),
    ].filter(({ lines }) => lines.length > 0),
  );
  /** Answers of each Cloud Run service before, during and after the measured load, so that errors are not mixed. */
  protected readonly phases = computed(() =>
    this.resources()
      .map((resource) => ({ title: resource.title, rows: answersByPhase(resource, this.load()) }))
      .filter(({ rows }) => rows.length > 0),
  );
  protected readonly withLatency = computed(() =>
    this.resources().filter(({ latency }) => latency.length > 0),
  );
  /** Whether there is anything to open: before the collection, only the names of the resources are known. */
  protected readonly measured = computed(
    () => this.charts().length > 0 || this.resources().some(({ main }) => main.length > 0),
  );
  /** Whether Redis was not monitored. Nobody has to say whether the application uses it, so the report only names the gap. */
  protected readonly withoutRedis = computed(() => {
    const resources = this.infrastructure()?.resources ?? [];
    return resources.length > 0 && resources.every(({ type }) => type !== 'REDIS');
  });
  /** A load shorter than about two minutes may contain no full minute of Google's measurements. */
  protected readonly noFullMinute = computed(() => {
    const measured = this.resources()
      .flatMap(({ metrics }) => metrics)
      .filter(({ missing }) => !missing);
    return measured.length > 0 && measured.every(({ overall }) => (overall ?? null) === null);
  });
  /** The configuration of some resource was only read after the load, so it may have been another one then. */
  protected readonly readLate = computed(() =>
    (this.infrastructure()?.resources ?? []).some(
      ({ configurations }) => configurations[0]?.moment === 'AFTER_LOAD',
    ),
  );

  protected readonly conclusion = computed(() => {
    const found = generatorConclusion(this.execution(), this.infrastructure()?.kronos ?? null);
    return { ...CONCLUSIONS[found.kind], facts: found.facts };
  });
  protected readonly transport = computed(() => transportErrors(this.execution()));
  /** The NAT measurement itself, to tell a real zero, a load without a full minute and a missing value apart. */
  protected readonly nat = computed(() => {
    const metric = this.kronos()?.metrics.find(({ id }) => id === 'natDrops') ?? null;
    if (!metric) {
      return null;
    }
    return {
      total: metric.overall ?? null,
      highest: metric.highestMinute ?? null,
      missing: metric.missing ? MISSING_REASONS[metric.missing] : null,
    };
  });
  protected readonly retransmitted = computed(() => {
    const network = this.execution().generator?.network;
    return network && network.sentSegments > 0 && network.retransmittedSegments >= 0
      ? (network.retransmittedSegments / network.sentSegments) * 100
      : null;
  });

  private readonly samples = computed(() => this.recorded()?.generator ?? []);
  protected readonly generatorCharts = computed<ChartView[]>(() =>
    [
      {
        title: 'Processor of the load generator',
        unit: '%',
        lines: [
          ...this.sampled('Whole computer', 0, (values) => values.machineCpuPercent),
          ...this.sampled('k6, of the processors it may use', 1, (values) => values.k6CpuPercent),
        ],
      },
      {
        title: 'Network of the load generator, in each second',
        unit: 'MB',
        lines: [
          ...this.sampled('Received', 0, (values) => megabytes(values.receivedBytes)),
          ...this.sampled('Sent', 1, (values) => megabytes(values.sentBytes)),
        ],
      },
      {
        title: 'Open connections of the load generator',
        unit: 'connections',
        lines: this.sampled('Open connections', 0, (values) => values.connections),
      },
    ].filter(({ lines }) => lines.length > 0),
  );

  protected readonly amount = amount;
  protected readonly secondLabel = secondLabel;
  protected readonly megabytes = megabytes;

  /** The few values that show scaling and load at a glance, or null without any. The others are in the details. */
  protected highlights(resource: ResourceView): MetricRow[] | null {
    const values = resource.main.filter(({ id }) => HIGHLIGHTS.includes(id));
    return values.length > 0 ? values : null;
  }

  private metric(resource: ResourceView, id: string) {
    return resource.metrics.find((metric) => metric.id === id);
  }

  /** The same measurement of all resources that have it. Each resource keeps its colour in all charts. */
  private chart(title: string, unit: string, id: string): ChartView {
    return {
      title,
      unit,
      lines: this.resources().flatMap((resource, index) =>
        line(this.metric(resource, id), resource.title, index),
      ),
    };
  }

  private sampled(
    label: string,
    colour: number,
    read: (values: GeneratorSample) => number | null,
  ): ChartLine[] {
    const points = this.samples().map(({ second, values }) => ({ x: second, y: read(values) }));
    return points.some(({ y }) => y !== null) ? [{ label, colour, points }] : [];
  }
}

function megabytes(bytes: number | null | undefined): number | null {
  return bytes === null || bytes === undefined ? null : bytes / MEGABYTE;
}

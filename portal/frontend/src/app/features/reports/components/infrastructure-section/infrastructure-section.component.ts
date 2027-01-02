import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ApiError } from '~/core/services/api-error';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import {
  Infrastructure,
  InfrastructureStatus,
  ResourceStatus,
} from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { isRace } from '~/features/reports/utils/execution-figures';
import {
  ChartView,
  comparisonCharts,
  infrastructureView,
  resourceChart,
} from '~/features/reports/utils/infrastructure-view';
import { clockTime } from '~/features/reports/utils/report-time';
import { responsesByPhase, SAMPLE_SECONDS } from '~/features/reports/utils/resource-metrics';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { UsageTableComponent } from '../usage-table/usage-table.component';

const STATES: Record<InfrastructureStatus, { symbol: string; label: string; text: string }> = {
  OFF: {
    symbol: 'NOT_APPLICABLE',
    label: 'Not offered here',
    text: 'This Kronos does not read measurements from Google Cloud.',
  },
  NOT_RECORDED: {
    symbol: 'NOT_APPLICABLE',
    label: 'Not recorded',
    text: 'No measurements of the infrastructure exist for this run.',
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
    text: 'Google publishes its measurements some minutes after the load. The verdict is final and does not wait for them.',
  },
  COLLECTED: { symbol: 'OK', label: 'Collected', text: 'Measured by Google Cloud.' },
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
/** A resource says only what is not complete. */
const INCOMPLETE: Partial<Record<ResourceStatus, string>> = {
  PARTIAL: 'Some data missing',
  UNAVAILABLE: 'No data',
};

/**
 * What the resources of the application used during one workload, as far as somebody named them for the monitoring.
 * Evidence only: nothing here is judged, and a missing value always says why it is missing.
 */
@Component({
  selector: 'kronos-infrastructure-section',
  imports: [
    ChartListComponent,
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
    MeasuredPipe,
    MessageComponent,
    StatusIndicatorComponent,
    UsageTableComponent,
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

  protected readonly incomplete = INCOMPLETE;
  protected readonly sampleSeconds = SAMPLE_SECONDS;
  protected readonly state = computed(() => {
    const infrastructure = this.infrastructure();
    return infrastructure ? STATES[infrastructure.status] : null;
  });
  protected readonly race = computed(() => isRace(this.execution().workload));
  protected readonly view = computed(() =>
    infrastructureView(this.execution(), this.infrastructure()),
  );
  /** Before the collection, only the names of the resources are known. */
  protected readonly measured = computed(() =>
    this.view().resources.filter(({ overview }) => overview.length > 0),
  );

  /** Whether any value belongs to the benchmark. Without one, there is nothing to explain about it. */
  protected readonly sampled = computed(() => this.view().minutes.touching.length > 0);
  /** Whether Google has no value for some minute of the benchmark, although it has others of the same measurement. */
  protected readonly gaps = computed(() => {
    const { resources, minutes } = this.view();
    return resources.some(({ metrics }) =>
      metrics.some(({ points }) =>
        points.some(({ second, value }) => value === null && minutes.touching.includes(second)),
      ),
    );
  });

  /** "2 full minutes, 12:28:00 to 12:30:00", or null without any. */
  protected readonly fullMinutes = computed(() => {
    const { minutes, start } = this.view();
    const { full } = minutes;
    if (full.length === 0) {
      return null;
    }
    const words = `${full.length} full ${full.length === 1 ? 'minute' : 'minutes'}`;
    if (!start) {
      return words;
    }
    const from = Date.parse(start);
    const half = SAMPLE_SECONDS / 2;
    const first = clockTime(from, full[0] - half, SAMPLE_SECONDS);
    return `${words}, ${first} to ${clockTime(from, full.at(-1)! + half, SAMPLE_SECONDS)}`;
  });
  /** A peak above a configured limit needs its explanation, and only services with estimated percentiles can have one. */
  protected readonly estimated = computed(() =>
    this.measured().some(({ overview }) => overview.some(({ p99 }) => !!p99)),
  );
  protected readonly concurrency = computed(() =>
    this.measured().some(({ overview }) => overview.some(({ id }) => id === 'concurrency')),
  );

  protected readonly charts = computed<ChartView[]>(() => {
    const { resources } = this.view();
    const several = resources.filter(({ type }) => type === 'CLOUD_RUN').length > 1;
    const named = (title: string, name: string) => (several ? `${title}: ${name}` : title);
    return [
      ...comparisonCharts(resources, 'CPU utilization', '%', 'cpu'),
      ...comparisonCharts(resources, 'Instance count', 'instances', 'instances'),
      ...resources.map((resource) =>
        resourceChart(
          resource,
          named('Peak concurrency per instance', resource.title),
          'requests',
          [
            { id: 'concurrency', label: 'Avg of the instances', colour: 0 },
            { id: 'concurrencyP99', label: 'p99 (est.)', colour: 2 },
          ],
        ),
      ),
      ...comparisonCharts(resources, 'Connections', 'connections', 'connections'),
      ...comparisonCharts(resources, 'Connected clients', 'connections', 'clients'),
    ].filter(({ lines }) => lines.length > 0);
  });
  /** HTTP responses of each service before, during and after the measured load, so that errors are not mixed. */
  protected readonly phases = computed(() => {
    const { resources, load } = this.view();
    return resources
      .map((resource) => ({ title: resource.title, rows: responsesByPhase(resource, load) }))
      .filter(({ rows }) => rows.length > 0);
  });
}

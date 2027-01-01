import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MessageComponent } from '~/shared/components/message/message.component';
import { GeneratorSample, Infrastructure, MISSING_REASONS } from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { whole } from '~/shared/utils/numbers';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { ChartView, infrastructureView } from '~/features/reports/utils/infrastructure-view';
import { generatorConclusion, transportErrors } from '~/features/reports/utils/load-generator';
import { amount } from '~/features/reports/utils/resource-metrics';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { ChartLine } from '../time-chart/time-chart.component';
import { UsageRow, UsageTableComponent } from '../usage-table/usage-table.component';

const MEGABYTE = 1_000_000;

const CONCLUSIONS = {
  SIGNS: 'Possible limit on the side of Kronos',
  UNCLEAR: 'It cannot be said whether Kronos was a limit',
  NONE: 'No sign of a limit on the side of Kronos, which does not prove that there was none',
  NOT_RECORDED: 'Nothing is recorded about the load generator',
} as const;

/**
 * Whether Kronos itself may have limited one workload: what the load generator and its computer used, and the errors of its
 * network. It names facts, never a cause.
 */
@Component({
  selector: 'kronos-generator-section',
  imports: [ChartListComponent, MeasuredPipe, MessageComponent, UsageTableComponent],
  templateUrl: './generator-section.component.html',
  styleUrl: '../../styles/report.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class GeneratorSectionComponent {
  readonly execution = input.required<ExecutionResult>();
  /** With the computer of Kronos as Google sees it. Null until the portal has answered. */
  readonly infrastructure = input<Infrastructure | null>(null);

  protected readonly view = computed(() =>
    infrastructureView(this.execution(), this.infrastructure()),
  );
  protected readonly conclusion = computed(() => {
    const found = generatorConclusion(this.execution(), this.infrastructure()?.kronos ?? null);
    return { ...found, heading: CONCLUSIONS[found.kind] };
  });

  /** Averages of the measured load beside the highest second of the whole run of k6. */
  protected readonly usage = computed<UsageRow[]>(() => {
    const { generator, workload } = this.execution();
    const machine = generator?.machine;
    const row = (
      id: string,
      label: string,
      average: number | null | undefined,
      highest: number | null | undefined,
      unit: string,
      configured: string | null = null,
    ): UsageRow => ({
      id,
      label,
      average: amount(average, unit) ?? 'Not recorded',
      highest: amount(highest, unit) ?? 'Not recorded',
      configured,
    });
    const processors = generator?.availableProcessors;
    const users = [
      workload.preAllocatedVUs ? `${whole(workload.preAllocatedVUs)} prepared, ` : '',
      `max ${whole(workload.maxVUs)}`,
    ].join('');
    return [
      ...(generator
        ? [
            row(
              'k6Cpu',
              'CPU utilization, k6',
              generator.averageCpuPercent,
              generator.peakCpuPercent,
              '%',
              processors ? `${amount(processors)} processors` : null,
            ),
            row(
              'machineCpu',
              'CPU utilization, machine',
              machine?.averageCpuPercent,
              machine?.peakCpuPercent,
              '%',
            ),
            {
              ...row('k6Memory', 'Memory, k6', null, generator.peakMemoryMegabytes, 'MB'),
              average: null,
            },
            row(
              'machineMemory',
              'Memory utilization, machine',
              machine?.averageMemoryPercent,
              machine?.peakMemoryPercent,
              '%',
            ),
          ]
        : []),
      // k6 reports how many virtual users it had created. It does not say how many were busy.
      {
        ...row('virtualUsers', 'Virtual users, allocated', null, generator?.peakVUs, '', users),
        average: null,
      },
      ...(generator?.network
        ? [
            {
              ...row(
                'connections',
                'Open connections',
                null,
                generator.network.peakConnections,
                '',
              ),
              average: null,
            },
          ]
        : []),
    ];
  });

  protected readonly transport = computed(() => transportErrors(this.execution()));
  protected readonly retransmitted = computed(() => {
    const network = this.execution().generator?.network;
    return network && network.sentSegments > 0 && network.retransmittedSegments >= 0
      ? (network.retransmittedSegments / network.sentSegments) * 100
      : null;
  });
  /** The NAT measurement itself, to tell a real zero and a missing value apart. Null when nobody measured it. */
  protected readonly nat = computed(() => {
    const metric = this.view().kronos?.metrics.find(({ id }) => id === 'natDrops');
    return metric
      ? {
          total: metric.overall ?? null,
          missing: metric.missing
            ? MISSING_REASONS[metric.missing]
            : 'Google returned no value for these minutes',
        }
      : null;
  });
  /** The same computer as Google sees it. */
  protected readonly machine = computed<UsageRow[]>(() =>
    (this.view().kronos?.details ?? []).map(
      ({ id, label, aggregation, overall, highest, configured, missing }) => ({
        id,
        label,
        // The total of the packets that Cloud NAT dropped stands above the table.
        average: aggregation === 'total' ? null : overall,
        highest,
        configured,
        missing,
      }),
    ),
  );

  protected readonly charts = computed<ChartView[]>(() =>
    [
      {
        title: 'CPU utilization of the load generator',
        unit: '%',
        lines: [
          ...this.sampled('Machine', 0, (values) => values.machineCpuPercent),
          ...this.sampled('k6', 1, (values) => values.k6CpuPercent),
        ],
      },
      {
        title: 'Network throughput of the load generator',
        unit: 'MB/s',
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
  protected readonly megabytes = megabytes;

  private sampled(
    label: string,
    colour: number,
    read: (values: GeneratorSample) => number | null,
  ): ChartLine[] {
    const points = this.view().samples.map(({ second, values }) => ({
      x: second,
      y: read(values),
    }));
    return points.some(({ y }) => y !== null) ? [{ label, colour, points }] : [];
  }
}

function megabytes(bytes: number | null | undefined): number | null {
  return bytes === null || bytes === undefined ? null : bytes / MEGABYTE;
}

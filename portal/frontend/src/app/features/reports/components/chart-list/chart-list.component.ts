import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ChartView } from '~/features/reports/utils/infrastructure-view';
import { TimeChartComponent } from '../time-chart/time-chart.component';

/** Charts of one workload beside each other, all with the same time axis. */
@Component({
  selector: 'kronos-chart-list',
  imports: [TimeChartComponent],
  templateUrl: './chart-list.component.html',
  styleUrl: './chart-list.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'charts' },
})
export class ChartListComponent {
  readonly charts = input.required<ChartView[]>();
  /** Length of the measured load in seconds, which starts at 0. */
  readonly load = input.required<number>();
  readonly start = input<string | null>(null);
  readonly range = input<{ from: number; to: number }>();
  /** How many seconds each point stands for, such as a minute of Google. */
  readonly sampleSeconds = input<number>();
}

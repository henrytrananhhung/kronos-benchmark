import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  viewChild,
} from '@angular/core';
import {
  Chart,
  ChartDataset,
  Legend,
  LinearScale,
  LineController,
  LineElement,
  PointElement,
  Tooltip,
} from 'chart.js';

export interface ChartLine {
  label: string;
  values: (number | null)[];
  /** A target is drawn as a thin dashed line, so that it never looks like a measured value. */
  target?: boolean;
}

// A tested set of colours. Their order is fixed.
const COLOURS = ['#257de0', '#f47230', '#00b894'];
const TARGET = '#5f6368';
const GRID = '#e3e4e8';
const TEXT = '#44474e';
/** Width of a chart on an A4 page. */
const PRINT_WIDTH = 660;

Chart.register(Legend, LinearScale, LineController, LineElement, PointElement, Tooltip);

/** Values over the seconds of a test. The same numbers are in a table next to it. */
@Component({
  selector: 'kronos-time-chart',
  templateUrl: './time-chart.component.html',
  styleUrl: './time-chart.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '(window:beforeprint)': 'chart?.resize(PRINT_WIDTH, 200)',
    '(window:afterprint)': 'chart?.resize()',
  },
})
export class TimeChartComponent {
  readonly title = input.required<string>();
  readonly unit = input.required<string>();
  readonly lines = input.required<ChartLine[]>();

  private readonly canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  protected readonly PRINT_WIDTH = PRINT_WIDTH;
  protected chart: Chart<'line', { x: number; y: number | null }[]> | null = null;

  constructor() {
    afterNextRender(() => this.create());
    effect(() => {
      const datasets = this.datasets();
      if (this.chart) {
        this.chart.data.datasets = datasets;
        this.chart.update();
      }
    });
    inject(DestroyRef).onDestroy(() => this.chart?.destroy());
  }

  private create(): void {
    this.chart = new Chart<'line', { x: number; y: number | null }[]>(this.canvas().nativeElement, {
      type: 'line',
      data: { datasets: this.datasets() },
      options: {
        animation: false,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: {
            type: 'linear',
            min: 0,
            title: { display: true, text: 'Second of the test', color: TEXT },
            ticks: { color: TEXT, precision: 0 },
            grid: { display: false },
          },
          y: {
            beginAtZero: true,
            title: { display: true, text: this.unit(), color: TEXT },
            // There is no half operation.
            ticks: { color: TEXT, ...(this.unit() === 'ms' ? {} : { precision: 0 }) },
            grid: { color: GRID },
            border: { display: false },
          },
        },
        plugins: {
          legend: {
            display: this.lines().length > 1,
            align: 'start',
            labels: { color: TEXT, boxHeight: 0, boxWidth: 24 },
          },
          tooltip: {
            callbacks: {
              title: (items) => `Second ${items[0]?.parsed.x ?? ''}`,
              label: (item) =>
                `${item.dataset.label}: ${item.parsed.y?.toLocaleString('en-US') ?? '–'} ${this.unit()}`,
            },
          },
        },
      },
    });
  }

  private datasets(): ChartDataset<'line', { x: number; y: number | null }[]>[] {
    let colour = 0;
    return this.lines().map((line) => {
      const stroke = line.target ? TARGET : COLOURS[colour++];
      return {
        label: line.label,
        data: line.values.map((y, x) => ({ x, y })),
        borderColor: stroke,
        backgroundColor: stroke,
        borderWidth: line.target ? 1.5 : 2,
        borderDash: line.target ? [6, 4] : [],
        pointRadius: line.values.length === 1 ? 4 : 0,
        pointHoverRadius: 4,
        pointHitRadius: 8,
      };
    });
  }
}

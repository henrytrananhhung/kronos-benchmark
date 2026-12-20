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
  Plugin,
  PointElement,
  Tooltip,
} from 'chart.js';

type Point = { x: number; y: number | null };

export interface ChartLine {
  label: string;
  /** One value for each second from 0 on. */
  values?: (number | null)[];
  /** Values at any time, instead of one for each second. A null is a gap in the line. */
  points?: Point[];
  /** Keeps the colour of a thing the same in several charts. Without it, the lines take the colours in order. */
  colour?: number;
  /** A target is drawn as a thin dashed line, so that it never looks like a measured value. */
  target?: boolean;
}

// A tested set of colours. Their order is fixed.
const COLOURS = ['#257de0', '#f47230', '#00b894', '#8a4fd3', '#c2255c'];
const TARGET = '#5f6368';
const GRID = '#e3e4e8';
const TEXT = '#44474e';
const SHADE = '#eef1f6';
/** There is no half operation or instance. */
const WHOLE_UNITS = ['operations per second', 'operations', 'instances', 'connections'];
/** Width of a chart on an A4 page. */
const PRINT_WIDTH = 660;

Chart.register(Legend, LinearScale, LineController, LineElement, PointElement, Tooltip);

/**
 * Values over the seconds of a test. The same numbers are in a table next to it. With a load window, the axis also shows
 * the time before and after the load, and the load is shaded.
 */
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
  /** Length of the measured load in seconds, which starts at 0. */
  readonly load = input<number>();
  /** Seconds that the axis shows, so that several charts can be compared. */
  readonly range = input<{ from: number; to: number }>();

  private readonly canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  protected readonly PRINT_WIDTH = PRINT_WIDTH;
  protected chart: Chart<'line', Point[]> | null = null;

  constructor() {
    afterNextRender(() => this.create());
    effect(() => {
      const datasets = this.datasets();
      const axis = this.axis();
      if (this.chart) {
        this.chart.data.datasets = datasets;
        Object.assign(this.chart.options.scales!['x']!, axis);
        this.chart.update();
      }
    });
    inject(DestroyRef).onDestroy(() => this.chart?.destroy());
  }

  private create(): void {
    this.chart = new Chart<'line', Point[]>(this.canvas().nativeElement, {
      type: 'line',
      plugins: [this.shade()],
      data: { datasets: this.datasets() },
      options: {
        animation: false,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: {
            type: 'linear',
            ...this.axis(),
            title: {
              display: true,
              text:
                this.load() === undefined
                  ? 'Second of the test'
                  : 'Seconds since the start of the measured load (shaded)',
              color: TEXT,
            },
            ticks: { color: TEXT, precision: 0 },
            grid: { display: false },
          },
          y: {
            beginAtZero: true,
            title: { display: true, text: this.unit(), color: TEXT },
            ticks: { color: TEXT, ...(WHOLE_UNITS.includes(this.unit()) ? { precision: 0 } : {}) },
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

  private axis(): { min: number; max?: number } {
    const range = this.range();
    return range ? { min: range.from, max: range.to } : { min: 0 };
  }

  /** The measured load as an area behind the lines. */
  private shade(): Plugin<'line'> {
    return {
      id: 'load',
      beforeDatasetsDraw: ({ ctx, chartArea, scales }) => {
        const load = this.load();
        if (load === undefined) {
          return;
        }
        const left = Math.max(scales['x'].getPixelForValue(0), chartArea.left);
        const right = Math.min(scales['x'].getPixelForValue(load), chartArea.right);
        ctx.save();
        ctx.globalCompositeOperation = 'destination-over';
        ctx.fillStyle = SHADE;
        // A race is so short that its area would be invisible.
        ctx.fillRect(left, chartArea.top, Math.max(right - left, 2), chartArea.height);
        ctx.restore();
      },
    };
  }

  private datasets(): ChartDataset<'line', Point[]>[] {
    let colour = 0;
    return this.lines().map((line) => {
      const stroke = line.target ? TARGET : COLOURS[(line.colour ?? colour++) % COLOURS.length];
      const data = line.points ?? (line.values ?? []).map((y, x) => ({ x, y }));
      return {
        label: line.label,
        data,
        borderColor: stroke,
        backgroundColor: stroke,
        borderWidth: line.target ? 1.5 : 2,
        borderDash: line.target ? [6, 4] : [],
        // A few points are measurements, not a course: they are shown as such.
        pointRadius: line.points ? (data.length <= 20 ? 4 : 0) : data.length === 1 ? 4 : 0,
        pointHoverRadius: 4,
        pointHitRadius: 8,
        // The first and the last measurement lie on the edge and would be cut in half.
        clip: 6,
      };
    });
  }
}

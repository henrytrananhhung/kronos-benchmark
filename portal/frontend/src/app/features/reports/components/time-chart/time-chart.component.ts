import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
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
  LogarithmicScale,
  Plugin,
  PointElement,
  Tooltip,
} from 'chart.js';
import { decimal } from '~/shared/utils/numbers';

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
/** Width of a chart on an A4 page, two side by side. */
const PRINT_WIDTH = 330;
const PRINT_HEIGHT = 190;

Chart.register(
  Legend,
  LinearScale,
  LogarithmicScale,
  LineController,
  LineElement,
  PointElement,
  Tooltip,
);

/** "80 s before the measured load", "second 12 of the measured load", "40 s after the measured load". */
export function placeInLoad(second: number, load: number | undefined): string {
  const seconds = decimal(Math.round(second));
  if (second < 0) {
    return `${decimal(Math.round(-second))} s before the ${load === undefined ? 'start' : 'measured load'}`;
  }
  if (load === undefined) {
    return `Second ${seconds}`;
  }
  if (second > load) {
    return `${decimal(Math.round(second - load))} s after the measured load`;
  }
  return `Second ${seconds} of the measured load`;
}

/** "60 before" for a second before the start of the measured load, otherwise the second itself. */
export function secondLabel(second: number): string {
  return second < 0 ? `${decimal(-second)} before` : decimal(second);
}

/**
 * The clock time of a second of the chart, as "08:09:30", in the time zone of the reader like the rest of the page. With a
 * sample length, rounded to it: Google's minutes begin on the full minute, and the stored seconds are cut to whole ones.
 */
export function clockTime(start: number, second: number, sampleSeconds?: number): string {
  const step = sampleSeconds ? sampleSeconds * 1_000 : 0;
  const time = start + second * 1_000;
  return new Date(step ? Math.round(time / step) * step : time).toLocaleTimeString('en-GB', {
    hour12: false,
  });
}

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
    '(window:beforeprint)': 'chart?.resize(PRINT_WIDTH, PRINT_HEIGHT)',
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
  /** When second 0 was, as an ISO time, so that a tooltip can show the clock time. */
  readonly start = input<string | null>();
  /** Each point stands for this many seconds, such as one minute of Google; the tooltip shows its whole span. */
  readonly sampleSeconds = input<number>();
  /**
   * A logarithmic axis, for answer times: a few very slow seconds, for example before the measured load or at its
   * opening, then do not flatten the rest of the load into a line at the bottom.
   */
  readonly logarithmic = input(false);

  /**
   * How many values are below zero. Nothing that a report draws can be, so they are faults of the measurement: they
   * become gaps, and the chart says so instead of drawing them.
   */
  protected readonly invalid = computed(() =>
    this.lines()
      .flatMap((line) => line.values ?? line.points?.map(({ y }) => y) ?? [])
      .reduce<number>((sum, value) => (value !== null && value < 0 ? sum + 1 : sum), 0),
  );
  private readonly canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  protected readonly PRINT_WIDTH = PRINT_WIDTH;
  protected readonly PRINT_HEIGHT = PRINT_HEIGHT;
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
                  : (this.range()?.from ?? 0) < 0
                    ? 'Seconds before and after the start of the measured load (shaded)'
                    : 'Seconds from the start of the measured load (shaded)',
              color: TEXT,
            },
            ticks: {
              color: TEXT,
              precision: 0,
              callback: (value: string | number) => secondLabel(Number(value)),
            },
            grid: { display: false },
          },
          y: {
            ...(this.logarithmic() ? { type: 'logarithmic' as const } : { beginAtZero: true }),
            title: {
              display: true,
              text: this.logarithmic() ? `${this.unit()}, logarithmic scale` : this.unit(),
              color: TEXT,
            },
            ticks: {
              color: TEXT,
              ...(WHOLE_UNITS.includes(this.unit()) ? { precision: 0 } : {}),
              ...(this.logarithmic()
                ? { callback: (value: string | number) => logarithmicTick(Number(value)) }
                : {}),
            },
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
              title: (items) => this.tooltipTitle(items[0]?.parsed.x ?? null),
              label: (item) =>
                `${item.dataset.label}: ${
                  item.parsed.y === null || item.parsed.y === undefined
                    ? 'no value'
                    : `${decimal(item.parsed.y, 2)} ${this.unit()}`
                }`,
            },
          },
        },
      },
    });
  }

  /** Where the point lies in the benchmark, and when, never as a bare negative second. */
  private tooltipTitle(second: number | null): string[] {
    if (second === null) {
      return [];
    }
    const span = this.sampleSeconds();
    const start = this.start() ? Date.parse(this.start()!) : NaN;
    if (span) {
      const lines = [
        `Sample of ${span} s, its middle ${placeInLoad(second, this.load()).toLowerCase()}`,
      ];
      if (!Number.isNaN(start)) {
        lines.push(
          `${clockTime(start, second - span / 2, span)} to ${clockTime(start, second + span / 2, span)}`,
        );
      }
      return lines;
    }
    const place = placeInLoad(second, this.load());
    return Number.isNaN(start) ? [place] : [place, `at ${clockTime(start, second)}`];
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
      const data = (line.points ?? (line.values ?? []).map((y, x) => ({ x, y }))).map(
        ({ x, y }) => ({ x, y: y !== null && y < 0 ? null : y }),
      );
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

/** 1, 10, 100, 1,000 ms and the steps 2 and 5 between them; nothing else, so that the axis stays readable. */
function logarithmicTick(value: number): string {
  const power = 10 ** Math.floor(Math.log10(value));
  const step = Math.round(value / power);
  return [1, 2, 5].includes(step) && Math.abs(value - step * power) < power / 1_000
    ? decimal(value)
    : '';
}

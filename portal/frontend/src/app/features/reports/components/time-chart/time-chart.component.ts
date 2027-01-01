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
  ChartArea,
  ChartDataset,
  Legend,
  LinearScale,
  LineController,
  LineElement,
  LogarithmicScale,
  Plugin,
  PointElement,
  Scale,
  Tooltip,
} from 'chart.js';
import {
  clockTime,
  elapsedTime,
  momentInWords,
  PHASES,
  sampleInWords,
  timeTicks,
  timeZoneAt,
} from '~/features/reports/utils/report-time';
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
  /** A planned or configured value is a thin dashed line, so that it never looks like a measured one. */
  target?: boolean;
}

// A tested set of colours. Their order is fixed.
export const COLOURS = ['#257de0', '#f47230', '#00b894', '#8a4fd3', '#c2255c'];
const TARGET = '#5f6368';
const GRID = '#e3e4e8';
const TEXT = '#44474e';
const SHADE = '#eef1f6';
const BORDER = '#8a8f98';
/** There is no half request or instance. */
const WHOLE_UNITS = ['operations', 'instances', 'connections', 'requests'];
/** Room above the chart for the names of the phases, so that no line runs through them. */
const PHASE_HEIGHT = 16;
const PHASE_FONT = '11px Roboto, sans-serif';
/** Sizes of a chart on an A4 page: two side by side, or one over the whole width. Letter is a little wider. */
const PRINT_WIDTH = 330;
const PRINT_WIDTH_ALONE = 684;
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

/**
 * Values over the time of a test. The same numbers are in a table of the report. With a load, its start and its end are
 * marked and named, and the time before and after it can be shown as well.
 */
@Component({
  selector: 'kronos-time-chart',
  templateUrl: './time-chart.component.html',
  styleUrl: './time-chart.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '(window:beforeprint)': 'chart?.resize(printWidth(), PRINT_HEIGHT)',
    '(window:afterprint)': 'chart?.resize()',
  },
})
export class TimeChartComponent {
  readonly title = input.required<string>();
  readonly unit = input.required<string>();
  readonly lines = input.required<ChartLine[]>();
  /** Length of the measured load in seconds, which starts at 0. */
  readonly load = input<number>();
  /** Seconds that the axis shows, so that several charts can be compared. Without it, the measured load. */
  readonly range = input<{ from: number; to: number }>();
  /** When second 0 was, as an ISO time. Without it, the axis counts the time since its left edge. */
  readonly start = input<string | null>();
  /** Each point stands for this many seconds, such as one minute of Google: it is drawn as a step of this width. */
  readonly sampleSeconds = input<number>();
  /**
   * A logarithmic axis, for the latency: a few very slow seconds, for example before the measured load or at its
   * opening, then do not flatten the rest of the load into a line at the bottom.
   */
  readonly logarithmic = input(false);
  /** Stands alone in its row, so it has the whole width of a page. */
  readonly alone = input(false);

  /**
   * How many values are below zero. Nothing that a report draws can be, so they are faults of the measurement: they
   * become gaps, and the chart says so instead of drawing them.
   */
  protected readonly invalid = computed(
    () => this.values().filter((value) => value !== null && value < 0).length,
  );
  private readonly values = computed(() =>
    this.lines().flatMap((line) => line.values ?? line.points?.map(({ y }) => y) ?? []),
  );
  /** The labels of a logarithmic axis. The first and the last one are its ends. */
  private readonly steps = computed(() =>
    this.logarithmic() ? logarithmicSteps(this.values()) : [],
  );
  private readonly startMillis = computed(() => {
    const start = Date.parse(this.start() ?? '');
    return Number.isNaN(start) ? null : start;
  });
  private readonly canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  protected readonly printWidth = computed(() => (this.alone() ? PRINT_WIDTH_ALONE : PRINT_WIDTH));
  protected readonly PRINT_HEIGHT = PRINT_HEIGHT;
  protected chart: Chart<'line', Point[]> | null = null;

  constructor() {
    afterNextRender(() => this.create());
    effect(() => {
      const datasets = this.datasets();
      const axis = this.axis();
      const ends = this.ends();
      if (this.chart) {
        this.chart.data.datasets = datasets;
        Object.assign(this.chart.options.scales!['x']!, axis);
        Object.assign(this.chart.options.scales!['y']!, ends);
        this.chart.update();
      }
    });
    inject(DestroyRef).onDestroy(() => this.chart?.destroy());
  }

  private create(): void {
    this.chart = new Chart<'line', Point[]>(this.canvas().nativeElement, {
      type: 'line',
      plugins: [this.phases()],
      data: { datasets: this.datasets() },
      options: {
        animation: false,
        maintainAspectRatio: false,
        // Numbers as in the tables, whatever the language of the browser is.
        locale: 'en-US',
        layout: { padding: { top: this.load() === undefined ? 0 : PHASE_HEIGHT } },
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: {
            type: 'linear',
            ...this.axis(),
            afterBuildTicks: (axis: Scale) => {
              axis.ticks = timeTicks(axis.min, axis.max, this.startMillis()).map((value) => ({
                value,
              }));
            },
            ticks: {
              color: TEXT,
              maxRotation: 0,
              autoSkipPadding: 12,
              callback: (value: string | number) => this.timeOf(Number(value)),
            },
            grid: { display: false },
          },
          y: {
            ...(this.logarithmic()
              ? {
                  type: 'logarithmic' as const,
                  ...this.ends(),
                  afterBuildTicks: (axis: Scale) => {
                    const steps = this.steps();
                    if (steps.length > 0) {
                      axis.ticks = steps.map((value) => ({ value }));
                    }
                  },
                }
              : {
                  beginAtZero: true,
                  // A share has a whole. A chart that ends at the highest value would make every use look high. Every other
                  // axis has some room above it, so that no line runs along the edge.
                  ...(this.unit() === '%' ? { suggestedMax: 100 } : { grace: '5%' }),
                }),
            title: {
              display: true,
              text: this.logarithmic() ? `${this.unit()}, logarithmic scale` : this.unit(),
              color: TEXT,
            },
            ticks: {
              color: TEXT,
              ...(WHOLE_UNITS.includes(this.unit()) ? { precision: 0 } : {}),
              ...(this.logarithmic()
                ? { callback: (value: string | number) => decimal(Number(value)) }
                : {}),
            },
            grid: { color: GRID },
            border: { display: false },
          },
        },
        plugins: {
          legend: {
            display: this.lines().length > 1,
            // Below the chart, because the names of the phases stand above it.
            position: 'bottom',
            align: 'start',
            labels: { color: TEXT, boxHeight: 0, boxWidth: 24 },
          },
          tooltip: {
            callbacks: {
              title: (items) => this.tooltipTitle(items[0]?.parsed.x ?? null),
              label: (item) =>
                `${item.dataset.label}: ${
                  item.parsed.y === null || item.parsed.y === undefined
                    ? 'no data'
                    : `${decimal(item.parsed.y, 2)} ${this.unit()}`
                }`,
            },
          },
        },
      },
    });
  }

  /** The clock time of a second, or the time since the left edge of the axis when nobody knows when it was. */
  private timeOf(second: number): string {
    const start = this.startMillis();
    return start === null ? elapsedTime(second - this.edges().from) : clockTime(start, second);
  }

  /** When it was, how long the sample is, and where it lies in the benchmark. */
  private tooltipTitle(second: number | null): string[] {
    if (second === null) {
      return [];
    }
    const load = this.load() ?? 0;
    const span = this.sampleSeconds();
    if (!span) {
      return [this.timeOf(second), momentInWords(second, load)];
    }
    const start = this.startMillis();
    const edge = (at: number) => (start === null ? this.timeOf(at) : clockTime(start, at, span));
    return [
      `${edge(second - span / 2)} to ${edge(second + span / 2)}`,
      sampleInWords(second, load, span),
    ];
  }

  /** What the axis shows: the range that was asked for, or the measured load, or everything from second 0 on. */
  private edges(): { from: number; to?: number } {
    return this.range() ?? { from: 0, to: this.load() || undefined };
  }

  private axis() {
    const { from, to } = this.edges();
    const start = this.startMillis();
    return {
      min: from,
      ...(to === undefined ? {} : { max: to }),
      title: {
        display: true,
        text: start === null ? 'Elapsed time (m:ss)' : `Time (${timeZoneAt(start)})`,
        color: TEXT,
      },
    };
  }

  /** Where a logarithmic axis starts and ends. A linear one finds its ends by itself. */
  private ends(): { min?: number; max?: number } {
    const steps = this.steps();
    return steps.length > 0 ? { min: steps[0], max: steps.at(-1) } : {};
  }

  /** The measured load as an area behind the lines, its start and its end, and the names of the phases above the chart. */
  private phases(): Plugin<'line'> {
    return {
      id: 'phases',
      beforeDatasetsDraw: ({ ctx, chartArea, scales }) => {
        const load = this.load();
        if (load === undefined) {
          return;
        }
        const { left, right } = borders(scales['x'], chartArea, load);
        ctx.save();
        ctx.globalCompositeOperation = 'destination-over';
        ctx.fillStyle = SHADE;
        // A race is so short that its area would be invisible.
        ctx.fillRect(left, chartArea.top, Math.max(right - left, 2), chartArea.height);
        ctx.restore();
        ctx.save();
        ctx.strokeStyle = BORDER;
        ctx.setLineDash([3, 3]);
        for (const border of [left, right]) {
          ctx.beginPath();
          ctx.moveTo(border, chartArea.top - PHASE_HEIGHT);
          ctx.lineTo(border, chartArea.bottom);
          ctx.stroke();
        }
        ctx.restore();
      },
      afterDatasetsDraw: ({ ctx, chartArea, scales }) => {
        const load = this.load();
        if (load !== undefined) {
          this.namePhases(ctx, chartArea, borders(scales['x'], chartArea, load), load);
        }
      },
    };
  }

  /** "Pre-load", "Benchmark 12:27:13 to 12:30:13" and "Post-load", each only where it has room. */
  private namePhases(
    ctx: CanvasRenderingContext2D,
    area: ChartArea,
    { left, right }: { left: number; right: number },
    load: number,
  ): void {
    const start = this.startMillis();
    const name = PHASES.BENCHMARK;
    const times =
      start === null || load === 0
        ? name
        : `${name} ${clockTime(start, 0)} to ${clockTime(start, load)}`;
    ctx.save();
    ctx.fillStyle = TEXT;
    ctx.textBaseline = 'middle';
    ctx.textAlign = 'center';
    const width = (text: string) => ctx.measureText(text).width + 8;
    const write = (text: string, from: number, to: number) => {
      const half = width(text) / 2;
      const middle = within((from + to) / 2, area.left + half, area.right - half);
      ctx.fillText(text, middle, area.top - PHASE_HEIGHT / 2);
      return { from: middle - half, to: middle + half };
    };
    ctx.font = `600 ${PHASE_FONT}`;
    // The benchmark always has its name, also a race, which is hardly wider than a line.
    const benchmark = write(width(times) <= right - left ? times : name, left, right);
    ctx.font = PHASE_FONT;
    const before = Math.min(left, benchmark.from);
    if (width(PHASES.PRE_LOAD) <= before - area.left) {
      write(PHASES.PRE_LOAD, area.left, before);
    }
    const after = Math.max(right, benchmark.to);
    if (width(PHASES.POST_LOAD) <= area.right - after) {
      write(PHASES.POST_LOAD, after, area.right);
    }
    ctx.restore();
  }

  private datasets(): ChartDataset<'line', Point[]>[] {
    let colour = 0;
    const sampled = this.sampleSeconds() !== undefined;
    return this.lines().map((line) => {
      const stroke = line.target ? TARGET : COLOURS[(line.colour ?? colour++) % COLOURS.length];
      const data = (line.points ?? (line.values ?? []).map((y, x) => ({ x, y }))).map(
        ({ x, y }) => ({ x, y: y !== null && y < 0 ? null : y }),
      );
      const few = line.points ? data.length <= 20 : data.length === 1;
      return {
        label: line.label,
        data,
        borderColor: stroke,
        backgroundColor: stroke,
        borderWidth: line.target ? 1.5 : 2,
        borderDash: line.target ? [6, 4] : [],
        // A sample stands for its whole minute. A line between two of them would show values that nobody measured.
        stepped: sampled && !line.target ? 'middle' : false,
        // A few points are measurements, not a course: they are shown as such.
        pointRadius: few && !line.target ? (sampled ? 3 : 4) : 0,
        pointHoverRadius: 4,
        pointHitRadius: 8,
        // The first and the last measurement lie on the edge and would be cut in half.
        clip: 6,
      };
    });
  }
}

/** Where the measured load starts and ends in the chart. */
function borders(axis: Scale, area: ChartArea, load: number): { left: number; right: number } {
  const at = (second: number) => within(axis.getPixelForValue(second), area.left, area.right);
  return { left: at(0), right: at(load) };
}

function within(value: number, least: number, most: number): number {
  return Math.min(Math.max(value, least), most);
}

/**
 * 1, 2, 5, 10, 20 and so on: from the last of these steps below all values to the first one above them. So also values that
 * lie close together, such as 202 and 216 ms, stand between two labels. Empty without a value above zero.
 */
function logarithmicSteps(values: (number | null)[]): number[] {
  const drawn = values.filter((value): value is number => value !== null && value > 0);
  if (drawn.length === 0) {
    return [];
  }
  const lowest = Math.min(...drawn);
  const highest = Math.max(...drawn);
  const steps: number[] = [];
  for (let power = Math.floor(Math.log10(lowest)); 10 ** power <= 10 * highest; power++) {
    steps.push(...[1, 2, 5].map((step) => step * 10 ** power));
  }
  const first = steps.filter((step) => step <= lowest).length - 1;
  return steps.slice(Math.max(0, first), steps.findIndex((step) => step > highest) + 1);
}

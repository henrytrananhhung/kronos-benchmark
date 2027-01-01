import { TestBed } from '@angular/core/testing';
import { Chart, ChartConfiguration } from 'chart.js';
import { ChartLine, TimeChartComponent } from './time-chart.component';

/** What Chart.js calls to write the labels of the time axis and the title of a tooltip. */
interface Callbacks {
  tick: (value: number) => string;
  title: (items: { parsed: { x: number } }[]) => string[];
}

describe('TimeChartComponent', () => {
  /** Nothing is drawn: that needs a canvas, which the test browser does not have. */
  function create(inputs: { lines: ChartLine[] } & Record<string, unknown>) {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const fixture = TestBed.createComponent(TimeChartComponent);
    const all = { title: 'Open operations', unit: 'operations', ...inputs };
    Object.entries(all).forEach(([name, value]) => fixture.componentRef.setInput(name, value));
    fixture.detectChanges();
    return fixture;
  }
  const show = (values: (number | null)[]) =>
    create({ lines: [{ label: 'Open', values }] }).nativeElement as HTMLElement;
  const textOf = (element: HTMLElement) => element.textContent.replace(/\s+/g, ' ');

  /** What the chart was told to draw. */
  function configured(inputs: { lines: ChartLine[] } & Record<string, unknown>) {
    const component = create(inputs).componentInstance as unknown as { chart: Chart<'line'> };
    const { data, options } = component.chart.config as ChartConfiguration<'line'>;
    const axis = options!.scales!['x']!;
    return {
      data,
      axis,
      value: options!.scales!['y']!,
      tick: axis.ticks!.callback as unknown as Callbacks['tick'],
      title: options!.plugins!.tooltip!.callbacks!.title as unknown as Callbacks['title'],
    };
  }
  /** One minute of Google before the load, one that touches its start, and one after it. */
  const SAMPLED = {
    lines: [
      {
        label: 'Service',
        points: [
          { x: -164, y: 1 },
          { x: -14, y: 2 },
          { x: 226, y: null },
        ],
      },
      { label: 'Configured maximum', target: true, points: [{ x: -164, y: 200 }] },
    ],
    load: 180,
    range: { from: -194, to: 256 },
    sampleSeconds: 60,
  };

  afterEach(() => vi.restoreAllMocks());

  it('leaves out values below zero and says so, instead of drawing them', () => {
    expect(textOf(show([1, -2, null, -3]))).toContain(
      'Left out: 2 invalid measurements, below zero.',
    );
    expect(textOf(show([1, 0, null]))).not.toContain('Left out');
    const { data } = configured({ lines: [{ label: 'Open', values: [1, -2, null] }] });
    expect(data.datasets[0].data).toEqual([
      { x: 0, y: 1 },
      { x: 1, y: null },
      { x: 2, y: null },
    ]);
  });

  it('has a title that everybody sees, and says to screen readers where the numbers are', () => {
    const element = show([1]);

    expect(element.querySelector('figcaption')!.textContent).toBe('Open operations');
    expect(element.querySelector('canvas')!.getAttribute('aria-label')).toBe(
      'Open operations. The numbers are in the tables of this report.',
    );
  });

  it('shows clock times with their time zone, also before the load', () => {
    const { axis, tick, title } = configured({ ...SAMPLED, start: '2026-12-20T10:00:14Z' });

    expect((axis as { title: { text: string } }).title.text).toMatch(/^Time \((GMT|UTC).*\)$/);
    expect(tick(-164)).toMatch(/^\d\d:57:30$/);
    expect(title([{ parsed: { x: -164 } }])).toEqual([
      expect.stringMatching(/^\d\d:57:00 to \d\d:58:00$/),
      '1-min sample, pre-load',
    ]);
    expect(title([{ parsed: { x: -14 } }])[1]).toBe('1-min sample, partly in the benchmark');
    expect(title([{ parsed: { x: 226 } }])[1]).toBe('1-min sample, post-load');
  });

  it('counts from the left edge without a recorded time, and never below zero', () => {
    const { axis, tick, title } = configured(SAMPLED);

    expect((axis as { title: { text: string } }).title.text).toBe('Elapsed time (m:ss)');
    expect([-194, -164, 0, 256].map(tick)).toEqual(['0:00', '0:30', '3:14', '7:30']);
    expect(title([{ parsed: { x: -164 } }])[0]).toBe('0:00 to 1:00');
  });

  it('draws a sample of a minute as a step, a gap as a gap, and a limit as a thin dashed line', () => {
    const [service, limit] = configured(SAMPLED).data.datasets;

    expect(service.stepped).toBe('middle');
    expect(service.borderDash).toEqual([]);
    // The stored seconds and values, unchanged.
    expect(service.data).toEqual(SAMPLED.lines[0].points);
    expect(limit.stepped).toBe(false);
    expect(limit.borderDash).toEqual([6, 4]);
    expect(limit.borderColor).not.toBe(service.borderColor);

    const [second] = configured({ lines: [{ label: 'Open', values: [1, 2] }], load: 2 }).data
      .datasets;
    expect(second.stepped).toBe(false);
  });

  it.each([
    ['half of a page', false, 330],
    ['the whole width of a page when it stands alone', true, 684],
  ])('has %s on paper', (_, alone, width) => {
    const fixture = create({ lines: [{ label: 'Open', values: [1, 2] }], alone });
    const { chart } = fixture.componentInstance as unknown as { chart: Chart<'line'> };
    const resize = vi.spyOn(chart, 'resize').mockImplementation(() => undefined);

    window.dispatchEvent(new Event('beforeprint'));
    expect(resize).toHaveBeenLastCalledWith(width, 190);
    window.dispatchEvent(new Event('afterprint'));
    expect(resize).toHaveBeenLastCalledWith();
  });

  it('shows a share with its whole, and a count without fractions and with some room above it', () => {
    const lines = [{ label: 'Service', values: [12, 14] }];

    expect(configured({ lines, unit: '%' }).value).toMatchObject({ suggestedMax: 100, grace: 0 });
    const count = configured({ lines, unit: 'instances' }).value;
    expect(count.suggestedMax).toBeUndefined();
    expect(count).toMatchObject({ grace: '5%' });
    expect((count.ticks as { precision?: number }).precision).toBe(0);
  });

  describe('with a logarithmic axis', () => {
    /** What the chart would label by itself. */
    const OWN = 7;
    /** The two ends of the axis, and its labels. */
    function axisOf(...values: (number | null)[]) {
      const lines = [{ label: 'p95', values }];
      const { value } = configured({ lines, unit: 'ms', logarithmic: true });
      const scale = { ticks: [{ value: OWN }] };
      value.afterBuildTicks!(scale as never);
      return { min: value.min, max: value.max, labels: scale.ticks.map((tick) => tick.value) };
    }

    it('puts values that lie close together between two labels', () => {
      expect(axisOf(202.4, null, 216.4)).toEqual({ min: 200, max: 500, labels: [200, 500] });
      expect(axisOf(200, 200)).toEqual({ min: 200, max: 500, labels: [200, 500] });
      expect(axisOf(99.9)).toEqual({ min: 50, max: 100, labels: [50, 100] });
    });

    it('labels every step between the ends, also below 1 ms', () => {
      expect(axisOf(0.33, 14.4)).toEqual({
        min: 0.2,
        max: 20,
        labels: [0.2, 0.5, 1, 2, 5, 10, 20],
      });
      expect(axisOf(10, 1_000).labels).toEqual([10, 20, 50, 100, 200, 500, 1_000, 2_000]);
    });

    it('follows values that arrive later', () => {
      const fixture = create({ lines: [{ label: 'p95', values: [3] }], logarithmic: true });
      const { chart } = fixture.componentInstance as unknown as { chart: Chart<'line'> };
      vi.spyOn(chart, 'update').mockImplementation(() => undefined);
      fixture.componentRef.setInput('lines', [{ label: 'p95', values: [3, 700] }]);
      fixture.detectChanges();

      expect(chart.config.options!.scales!['y']).toMatchObject({ min: 2, max: 1_000 });
    });

    it('leaves the axis to the chart when there is no value above zero', () => {
      expect(axisOf(null, 0)).toEqual({ min: undefined, max: undefined, labels: [OWN] });
    });
  });
});

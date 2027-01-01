import { TestBed } from '@angular/core/testing';
import { InfrastructureResource } from '~/shared/models/monitoring.model';
import { executionOf } from '~/shared/testing/execution';
import { infrastructureOf, metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { chartsOf, stubCharts } from '../time-chart/time-chart.stub';
import { InfrastructureDetailsComponent } from './infrastructure-details.component';

const LATENCY = metricOf({
  id: 'latencyP95',
  group: 'LATENCY',
  unit: 'ms',
  setting: null,
  kind: 'ESTIMATED',
  aggregation: 'PERCENTILE',
});

describe('InfrastructureDetailsComponent', () => {
  beforeEach(() => stubCharts(ChartListComponent));

  function show(
    resource: Partial<InfrastructureResource> = {},
    infrastructure = {},
    explained = true,
  ) {
    const fixture = TestBed.createComponent(InfrastructureDetailsComponent);
    fixture.componentRef.setInput('execution', executionOf());
    fixture.componentRef.setInput('explained', explained);
    fixture.componentRef.setInput(
      'infrastructure',
      infrastructureOf({ resources: [resourceOf(resource)], ...infrastructure }),
    );
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return { fixture, element, text: wordsOf(element) };
  }
  const measuring = (...metrics: ReturnType<typeof metricOf>[]) => ({
    executions: [{ executionId: 'sustained-1', metrics }],
  });

  it('lists every measurement with its source and calculation, and the latency of Cloud Run as another one', () => {
    const { element, text } = show(measuring(LATENCY, metricOf()));

    expect(cellsOf(element.querySelector('table.measurements'))).toEqual([
      ['Metric', 'Full minutes', 'Max 1-min sample', 'Configured', 'Source'],
      ['CPU utilization', '41.3%', '63.5%', '2 vCPU per instance', 'Observed, average'],
      ['Request latency, p95 (est.)', '41.3 ms', '63.5 ms', 'n/a', 'Estimated, percentile'],
    ]);
    expect(text).toContain('so it is not the end-to-end latency of Kronos');
    expect(show().text).not.toContain('end-to-end latency');
  });

  it('shows each minute by its clock time and its phase, and a minute without a value as such', () => {
    const { element } = show();
    const [times, values] = cellsOf(element.querySelector('table.minutes'));

    expect(times[0]).toMatch(/^Start of the minute \((GMT|UTC).*\)$/);
    expect(times[1]).toMatch(/^\d\d:\d9:00 Pre-load$/);
    expect(times[2]).toMatch(/^\d\d:\d0:00 Benchmark$/);
    expect(times[3]).toMatch(/^\d\d:\d1:00 Benchmark$/);
    expect(values).toEqual(['CPU utilization (%)', '2.0', '63.5', 'No data']);
  });

  it('tells the full minutes of the load, which the average covers, from those that it only touches', () => {
    const seconds = [-44, 16, 76, 136, 196, 256];
    const timing = {
      loadStartedAt: '2026-12-20T10:00:04Z',
      measuredFrom: '2026-12-20T10:00:14Z',
      measuredTo: '2026-12-20T10:03:14Z',
      loadEndedAt: '2026-12-20T10:03:20Z',
    };
    const { element } = show(
      measuring(metricOf({ points: seconds.map((second) => ({ second, value: 50 })) })),
      { executions: [{ id: 'sustained-1', timing, generator: [] }] },
    );
    const [times] = cellsOf(element.querySelector('table.minutes'));

    expect(times.slice(1).map((time) => time.replace(/^\d\d:\d\d:00 /, ''))).toEqual([
      'Pre-load',
      'Benchmark, partly',
      'Benchmark',
      'Benchmark',
      'Benchmark, partly',
      'Post-load',
    ]);
  });

  it.each([
    [9, [9]],
    [10, [5, 5]],
    [16, [8, 8]],
    [19, [7, 7, 5]],
  ])('divides %i minutes among tables that fit on a page, and loses none', (count, sizes) => {
    const points = Array.from({ length: count }, (_, index) => ({
      second: 16 + index * 60,
      value: index,
    }));
    const { element } = show(measuring(metricOf({ points })));
    const tables = [...element.querySelectorAll<HTMLTableElement>('table.minutes')];

    expect(tables.map((table) => cellsOf(table)[0].length - 1)).toEqual(sizes);
    expect(tables.flatMap((table) => cellsOf(table)[1].slice(1)).map(Number)).toEqual(
      points.map(({ value }) => value),
    );
    expect(tables.map((table) => wordsOf(table.caption))).toEqual(
      sizes.map((_, index) => (index === 0 ? 'Each minute' : 'Each minute, continued')),
    );
  });

  it('counts the minutes from zero when the time of the load is not recorded', () => {
    const [times] = cellsOf(show({}, { executions: [] }).element.querySelector('table.minutes'));

    expect(times.map((time) => time.split(' ')[0])).toEqual(['Start', '0:00', '1:00', '2:00']);
  });

  it('gives the reason of a missing measurement, and no row of empty minutes for it', () => {
    const lost = metricOf({
      id: 'memory',
      missing: 'NOT_YET_VISIBLE',
      aggregation: null,
      points: [],
    });
    const { element } = show(measuring(metricOf(), lost));

    expect(cellsOf(element.querySelector('table.measurements'))[2]).toEqual([
      'Memory utilization',
      'No data. Google has not published it yet',
      '2 vCPU per instance',
      'Observed',
    ]);
    expect(cellsOf(element.querySelector('table.minutes'))).toHaveLength(2);
  });

  it('shows every reading of the configuration, and the same values only once', () => {
    const settings = [
      { id: 'cpuAllocation', label: 'CPU allocation', value: 'only-during-requests' },
    ];
    const { text } = show({
      configurations: [
        {
          capturedAt: '2026-12-20T09:59:00Z',
          moment: 'BEFORE_LOAD',
          settings,
          readAgainAt: ['2026-12-20T10:00:00Z', '2026-12-20T10:04:30Z'],
        },
        { capturedAt: '2026-12-20T10:10:00Z', moment: 'AFTER_LOAD', settings, readAgainAt: [] },
      ],
    });

    expect(text.match(/only during requests/g)).toHaveLength(1);
    expect(text).toMatch(/Before the load, .*read again unchanged 2 times, last at \d\d:04:30/);
    expect(text).toMatch(/After the load, \d\d:10:00 · the same values/);
    expect(text).not.toContain('Here it was read only after the load');
  });

  it('has the configuration of the whole run only once in a report with several workloads', () => {
    const { element, text } = show({}, {}, false);

    expect(element.querySelector('table.minutes')).not.toBeNull();
    expect(element.querySelector('[aria-label="Configuration snapshots"]')).toBeNull();
    expect(text).toContain('are the same for the whole run: see the first workload');
  });

  it('says so when the configuration was read only after the load, or not at all', () => {
    const late = show({
      configurations: [
        {
          capturedAt: '2026-12-20T10:20:00Z',
          moment: 'AFTER_LOAD',
          settings: [],
          readAgainAt: [],
        },
      ],
    });
    expect(late.text).toContain('Here it was read only after the load');

    const never = show({ configurations: [], configurationProblem: 'NO_PERMISSION' });
    expect(never.text).toContain('Not available: Kronos has no permission to read it');
  });

  it('shows project, region and revision only when the portal sent them', () => {
    const names = { projectId: 'p-1', name: 'parking-api', region: 'asia', revision: 'r-7' };

    expect(show({ names }).text).toContain('parking-api Project p-1 · asia · revision r-7');
    expect(show().text).not.toContain('Project');
  });

  it('says that Redis is not monitored, without a claim about a cache', () => {
    expect(show().text).toContain(
      'Memorystore for Redis: monitoring not configured. It is optional, and this says nothing about whether the application uses a cache.',
    );
    expect(show({ type: 'REDIS', label: 'Redis instance 1' }).text).not.toContain(
      'monitoring not configured',
    );
  });

  it('draws the latency and the HTTP responses of a service, each with its own colours', () => {
    const { fixture } = show(
      measuring(
        metricOf({ id: 'answers5xx', unit: 'requests/s', setting: null }),
        metricOf({ id: 'answers2xx', unit: 'requests/s', setting: null }),
        LATENCY,
      ),
    );

    expect(
      chartsOf(fixture).map((chart) => [
        chart.title(),
        chart.unit(),
        chart.logarithmic(),
        chart.lines().map(({ label, colour }) => `${label} ${colour}`),
      ]),
    ).toEqual([
      ['HTTP responses: Cloud Run service 1', 'req/s', false, ['HTTP 2xx 2', 'HTTP 5xx 4']],
      ['Request latency: Cloud Run service 1', 'ms', true, ['p95 (est.) 1']],
    ]);
  });
});

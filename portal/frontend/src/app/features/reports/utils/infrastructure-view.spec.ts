import { InfrastructureMetric, InfrastructureResource } from '~/shared/models/monitoring.model';
import { executionOf } from '~/shared/testing/execution';
import { infrastructureOf, metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { comparisonCharts, infrastructureView, resourceChart } from './infrastructure-view';

function resource(
  id: string,
  metrics: InfrastructureMetric[],
  changes: Partial<InfrastructureResource> = {},
): InfrastructureResource {
  return resourceOf({
    id,
    label: id,
    executions: [{ executionId: 'sustained-1', metrics }],
    ...changes,
  });
}
const view = (...resources: InfrastructureResource[]) =>
  infrastructureView(executionOf(), infrastructureOf({ resources })).resources;
const settings = (id: string, value: string) => ({
  configurations: [
    {
      capturedAt: '2026-12-20T09:59:00Z',
      moment: 'BEFORE_LOAD' as const,
      settings: [{ id, label: id, value }],
      readAgainAt: [],
    },
  ],
});

describe('infrastructureView', () => {
  it('has one time axis for everything, which holds every minute and every sample completely', () => {
    const infrastructure = infrastructureOf();
    infrastructure.executions[0].generator = [
      { second: -75, values: {} as never },
      { second: 181, values: {} as never },
    ];
    const { range, load, start, minutes } = infrastructureView(executionOf(), infrastructure);

    expect(load).toBe(180);
    expect(start).toBe('2026-12-20T10:00:10Z');
    expect(range).toEqual({ from: -75, to: 181 });
    expect(minutes).toEqual({ full: [30, 90], touching: [30, 90] });
  });

  it('counts the same minutes as the worker, whatever part of a second the load started at', () => {
    const minute = 60_000;
    const around = Date.parse('2026-12-20T10:00:00Z');
    const length = 180_000;
    const different: string[] = [];
    for (let offset = 0; offset < minute; offset += 49) {
      const from = around + offset;
      const to = from + length;
      const ends = [-1, 0, 1, 2, 3, 4, 5, 6].map((index) => around + index * minute);
      // As the worker counts and stores them: by the exact times, and the middle cut to a whole second.
      const full = ends.filter((end) => end - minute >= from && end <= to).length;
      const touching = ends.filter((end) => end > from && end - minute < to).length;
      const points = ends.map((end) => ({
        second: Math.floor((end - minute / 2 - from) / 1_000),
        value: 50,
      }));
      const infrastructure = infrastructureOf({
        resources: [resource('api', [metricOf({ points })])],
      });
      infrastructure.executions[0].timing = {
        loadStartedAt: new Date(from - 10_000).toISOString(),
        measuredFrom: new Date(from).toISOString(),
        measuredTo: new Date(to).toISOString(),
        loadEndedAt: new Date(to + 1_000).toISOString(),
      };
      const { minutes } = infrastructureView(executionOf(), infrastructure);
      if (minutes.full.length !== full || minutes.touching.length !== touching) {
        different.push(`${offset} ms: ${minutes.full.length} of ${full} full`);
      }
    }

    expect(different).toEqual([]);
  });

  it('starts at the load when nothing was measured before it, also without recorded times', () => {
    const { range, load, start } = infrastructureView(executionOf(), null);

    expect({ range, load, start }).toEqual({ range: { from: 0, to: 1 }, load: 0, start: null });
  });
});

describe('comparisonCharts', () => {
  it('draws one line for each resource that has the measurement, always in its own colour', () => {
    const resources = view(
      resource('api', [metricOf()]),
      resource('database', [metricOf({ id: 'connections', unit: 'connections', setting: null })]),
      resource('jobs', [metricOf()]),
    );
    const [cpu] = comparisonCharts(resources, 'CPU utilization', '%', 'cpu');
    const [connections] = comparisonCharts(resources, 'Connections', 'connections', 'connections');

    expect(cpu.lines.map(({ label, colour }) => [label, colour])).toEqual([
      ['api', 0],
      ['jobs', 2],
    ]);
    expect(connections.lines.map(({ label, colour }) => [label, colour])).toEqual([
      ['database', 1],
    ]);
    expect(comparisonCharts(resources, 'Clients', 'connections', 'clients')).toEqual([]);
  });

  it('draws the configured limit only when it is the same for every line', () => {
    const connections = metricOf({
      id: 'connections',
      unit: 'connections',
      setting: 'maxConnections',
    });
    const limit = (...values: string[]) =>
      comparisonCharts(
        view(
          ...values.map((value, index) =>
            resource(`db-${index}`, [connections], settings('maxConnections', value)),
          ),
        ),
        'Connections',
        'connections',
        'connections',
      )[0].lines.filter(({ target }) => target);

    expect(limit('300', '300')).toMatchObject([
      { label: 'Configured maximum', points: [{ y: 300 }, { y: 300 }, { y: 300 }] },
    ]);
    expect(limit('300', '100')).toEqual([]);
    expect(limit('unknown')).toEqual([]);
  });

  it('draws no limit for a share, whose whole is the limit, and none that changed during the run', () => {
    const [cpu] = comparisonCharts(view(resource('api', [metricOf()])), 'CPU', '%', 'cpu');
    expect(cpu.lines.some(({ target }) => target)).toBe(false);

    const connections = metricOf({ id: 'connections', unit: 'connections', setting: 'limit' });
    const before = settings('limit', '300').configurations[0];
    const after = { ...settings('limit', '500').configurations[0], moment: 'AFTER_LOAD' as const };
    const changed = resource('db', [connections], {
      configurations: [before, after],
      configurationChanged: true,
    });
    const [chart] = comparisonCharts(view(changed), 'Connections', 'connections', 'connections');
    expect(chart.lines.some(({ target }) => target)).toBe(false);
  });

  it('gives each kind of resource its own chart when there are more resources than colours', () => {
    const services = Array.from({ length: 5 }, (_, index) =>
      resource(`api-${index}`, [metricOf()], { label: `Cloud Run service ${index + 1}` }),
    );
    const database = resource('db', [metricOf()], {
      type: 'CLOUD_SQL',
      label: 'Cloud SQL instance 1',
    });

    expect(
      comparisonCharts(view(...services, database), 'CPU utilization', '%', 'cpu').map(
        ({ title, lines }) => [title, lines.length],
      ),
    ).toEqual([
      ['CPU utilization: Cloud Run service', 5],
      ['CPU utilization: Cloud SQL instance', 1],
    ]);
  });
});

describe('resourceChart', () => {
  it('keeps a gap as a gap, and leaves out a measurement without any value', () => {
    const [api] = view(
      resource('api', [
        metricOf({ id: 'concurrency', unit: 'requests', setting: null }),
        metricOf({ id: 'concurrencyP99', setting: null, missing: 'NO_DATA', points: [] }),
      ]),
    );
    const { lines } = resourceChart(api, 'Concurrency', 'requests', [
      { id: 'concurrency', label: 'Avg', colour: 0 },
      { id: 'concurrencyP99', label: 'p99', colour: 2 },
    ]);

    expect(lines).toEqual([
      {
        label: 'Avg',
        colour: 0,
        points: [
          { x: -30, y: 2 },
          { x: 30, y: 63.5 },
          { x: 90, y: null },
        ],
      },
    ]);
  });
});

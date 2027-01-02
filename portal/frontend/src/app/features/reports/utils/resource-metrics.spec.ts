import {
  ConfigurationSnapshot,
  ConfiguredValue,
  InfrastructureMetric,
  InfrastructureResource,
} from '~/shared/models/monitoring.model';
import { metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { amount, minuteWindow, resourceView, responsesByPhase } from './resource-metrics';

function snapshot(
  settings: ConfiguredValue[],
  moment: ConfigurationSnapshot['moment'] = 'BEFORE_LOAD',
): ConfigurationSnapshot {
  return { capturedAt: '2026-12-20T09:59:00Z', moment, settings, readAgainAt: [] };
}
const setting = (id: string, value: string, unit?: string): ConfiguredValue => ({
  id,
  label: `stored ${id}`,
  value,
  unit,
});
const view = (
  metrics: InfrastructureMetric[],
  changes: Partial<InfrastructureResource> = {},
  load = 180,
) =>
  resourceView(
    resourceOf({ executions: [{ executionId: 'sustained-1', metrics }], ...changes }),
    'sustained-1',
    { load, start: null },
  );

describe('minuteWindow', () => {
  it('averages only the minutes completely inside the load, and finds the highest in every minute it touches', () => {
    // A load of 180 s that starts 10 s after a full minute: the minute around 20 runs from -10 to 50.
    const window = minuteWindow([-100, -40, 20, 80, 140, 200, 260], 180);

    expect(window.full).toEqual([80, 140]);
    expect(window.touching).toEqual([20, 80, 140, 200]);
  });

  it('has no full minute for a race, which is shorter than a minute', () => {
    const window = minuteWindow([-30, 30, 90], 5);

    expect(window.full).toEqual([]);
    expect(window.touching).toEqual([30]);
  });
});

describe('amount', () => {
  it('has one decimal, none for a large count, and never rounds a small value to zero', () => {
    expect([
      amount(39.5, '%'),
      amount(47, '%'),
      amount(97.52),
      amount(3_120.4, 'commands/s'),
    ]).toEqual(['39.5%', '47.0%', '97.5', '3,120 commands/s']);
    expect([amount(0.0228, '%'), amount(0.002, 'MB/s')]).toEqual(['0.023%', '0.002 MB/s']);
  });

  it('tells zero, a missing and an impossible value apart', () => {
    expect([amount(0, '%'), amount(null, '%'), amount(undefined), amount(-1, '%')]).toEqual([
      '0%',
      null,
      null,
      'Invalid measurement',
    ]);
  });
});

describe('responsesByPhase', () => {
  const responses = (id: string, values: (number | null)[]) =>
    metricOf({
      id,
      unit: 'requests/s',
      setting: null,
      kind: 'DERIVED',
      points: [-90, -30, 30, 90, 150, 210].map((second, index) => ({
        second,
        value: values[index],
      })),
    });

  it('keeps errors before the load apart from those during it, and counts per minute', () => {
    const resource = view([
      responses('answers2xx', [0.1, 4.5, 450, 450, 450, 0.05]),
      responses('answers5xx', [0, 1 / 60, 0, 0, 0, 0]),
    ]);

    expect(responsesByPhase(resource, 180)).toEqual([
      { label: '2xx', before: 276, during: 81_000, after: 3 },
      { label: '5xx', before: 1, during: 0, after: 0 },
    ]);
  });

  it('shows a phase without any value from Google as missing, never as zero', () => {
    const resource = view([responses('answers4xx', [null, null, 10, 10, 10, null])]);

    expect(responsesByPhase(resource, 180)).toEqual([
      { label: '4xx', before: null, during: 1_800, after: null },
    ]);
  });

  it('leaves out a class that Google did not report at all', () => {
    expect(responsesByPhase(view([metricOf()]), 180)).toEqual([]);
  });

  it('calculates no sum from a rate below zero', () => {
    const resource = view([responses('answers2xx', [0, 0, 10, -1, 10, 0])]);

    expect(responsesByPhase(resource, 180)[0].during).toBeNaN();
  });
});

describe('the overview of a resource', () => {
  it('has the values that say how full it was, in a fixed order, each with its p99 and its limit', () => {
    const { overview } = view(
      [
        metricOf({ id: 'requests', unit: 'requests/s', setting: null }),
        metricOf({
          id: 'concurrency',
          unit: 'requests',
          setting: 'concurrency',
          essential: false,
          overall: 36.7,
          highestMinute: 97.5,
        }),
        metricOf({
          id: 'concurrencyP99',
          unit: 'requests',
          kind: 'ESTIMATED',
          essential: false,
          highestMinute: 205,
        }),
        metricOf({ id: 'instances', unit: 'instances', setting: 'maxInstances', overall: 4 }),
        metricOf({ id: 'cpu', overall: 39.5, highestMinute: 47 }),
      ],
      {
        configurations: [
          snapshot([
            setting('cpu', '2', 'vCPU'),
            setting('concurrency', '200'),
            setting('minInstances', '3'),
            setting('maxInstances', '1000'),
          ]),
        ],
      },
    );

    expect(
      overview.map(({ label, average, highest, p99, configured }) => [
        label,
        average,
        highest,
        p99,
        configured,
      ]),
    ).toEqual([
      ['CPU utilization', '39.5%', '47.0%', null, '2 vCPU per instance'],
      ['Instance count', '4', '63.5', null, '3 to 1,000'],
      ['Peak concurrency per instance', '36.7', '97.5', '205', '200'],
    ]);
  });

  it('shows what the collector of an unknown kind of resource calls essential, with its stored name', () => {
    const { overview } = view(
      [
        metricOf({ id: 'queueDepth', label: 'Queue depth', unit: 'messages', setting: null }),
        metricOf({ id: 'age', label: 'Age', unit: 's', setting: null, essential: false }),
      ],
      { type: 'PUBSUB' as never },
    );

    expect(overview.map(({ label, highest }) => [label, highest])).toEqual([
      ['Queue depth', '63.5 messages'],
    ]);
  });

  it('gives the reason of a missing value, and keeps a real zero', () => {
    const { overview } = view([
      metricOf({ missing: 'NO_PERMISSION', overall: null, highestMinute: null, points: [] }),
      metricOf({ id: 'memory', overall: 0, highestMinute: 0 }),
    ]);

    expect(overview[0].missing).toBe('Kronos has no permission to read it');
    expect(overview[1]).toMatchObject({ average: '0%', highest: '0%', missing: null });
  });

  it('tells a load without a full minute from a full minute without a value', () => {
    const averages = (load: number) => {
      const { overview, details } = view(
        [metricOf({ overall: null }), metricOf({ id: 'memory' })],
        {},
        load,
      );
      return [overview[0].average, details[0].overall];
    };

    expect(averages(20)).toEqual(['No full minute', 'No full minute']);
    expect(averages(180)).toEqual(['No data', 'No data']);
  });

  it('never calls a percentile or a total an average: both stand in the details as what they are', () => {
    const { overview, details } = view([
      metricOf({ id: 'wait', label: 'Wait', aggregation: 'PERCENTILE' }),
      metricOf({ id: 'lost', label: 'Lost', unit: 'packets', aggregation: 'TOTAL', overall: 12 }),
    ]);

    expect(overview.map(({ label, average, highest }) => [label, average, highest])).toEqual([
      ['Wait', null, '63.5%'],
      ['Lost', null, '63.5 packets'],
    ]);
    expect(details.map(({ aggregation, overall }) => [aggregation, overall])).toEqual([
      ['percentile', '41.3%'],
      ['total', '12 packets'],
    ]);
  });
});

describe('the configured value of a measurement', () => {
  const configured = (setting: string, settings: ConfiguredValue[], changes = {}) =>
    view([metricOf({ setting, ...changes })], { configurations: [snapshot(settings)] }).overview[0]
      .configured;

  it('reads processors and memory of a machine from its name', () => {
    const tier = [setting('tier', 'db-custom-2-7680')];

    expect(configured('tier', tier)).toBe('2 vCPU');
    expect(configured('tier', tier, { id: 'memory', group: 'MEMORY' })).toBe('7,680 MB');
    expect(configured('tier', [setting('tier', 'db-f1-micro')])).toBe('db-f1-micro');
  });

  it('writes sizes and counts like every other number of the report', () => {
    expect(configured('memory', [setting('memory', '1536Mi')])).toBe('1,536 MiB per instance');
    expect(configured('maxClients', [setting('maxClients', '65000', 'connections')])).toBe(
      '65,000',
    );
  });

  it('tells a default, an unread configuration and a value without any limit apart', () => {
    expect(configured('maxConnections', [setting('cpu', '2')])).toBe('Default, not set');
    expect(view([metricOf()], { configurations: [] }).overview[0].configured).toBe('Not available');
    expect(view([metricOf({ setting: null })]).overview[0].configured).toBeNull();
  });
});

describe('the configuration of a resource', () => {
  const one = [setting('cpu', '1', 'vCPU')];
  const two = [setting('cpu', '2', 'vCPU')];

  it('names every change, also one that was undone later', () => {
    const resource = view([metricOf()], {
      configurationChanged: true,
      configurations: [snapshot(one), snapshot(two, 'DURING_LOAD'), snapshot(one, 'AFTER_LOAD')],
    });

    expect(resource.changes).toEqual([
      'stored cpu: 1 vCPU → 2 vCPU',
      'stored cpu: 2 vCPU → 1 vCPU',
    ]);
    expect(resource.readings.every((reading) => reading !== null)).toBe(true);
  });

  it('is not repeated when a later reading found the same', () => {
    const resource = view([metricOf()], {
      configurations: [snapshot(two), snapshot(two, 'AFTER_LOAD')],
    });

    expect(resource.changes).toEqual([]);
    expect(resource.readings).toEqual([[{ label: 'stored cpu', value: '2 vCPU' }], null]);
    expect(resource.sizesNote).toBe('Read before the load and after the load');
  });

  it('says why there is none', () => {
    const resource = view([metricOf()], {
      configurations: [],
      configurationProblem: 'NO_PERMISSION',
    });

    expect(resource.sizesNote).toBe('Not available: Kronos has no permission to read it');
  });
});

describe('the details of a resource', () => {
  it('keep each minute apart: a value, a gap and an impossible value', () => {
    const { details, latency, seconds } = view([
      metricOf({
        points: [
          { second: -30, value: 2 },
          { second: 30, value: null },
          { second: 90, value: -3 },
        ],
      }),
      metricOf({ id: 'latencyP95', group: 'LATENCY', unit: 'ms', kind: 'ESTIMATED' }),
    ]);

    expect(seconds).toEqual([-30, 30, 90]);
    expect(details.map(({ minutes }) => minutes)).toEqual([['2.0', null, 'Invalid measurement']]);
    expect(latency.map(({ label, kind }) => [label, kind])).toEqual([
      ['Request latency, p95 (est.)', 'Estimated'],
    ]);
  });
});

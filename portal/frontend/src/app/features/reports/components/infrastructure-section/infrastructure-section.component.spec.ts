import { TestBed } from '@angular/core/testing';
import { Infrastructure, InfrastructureResource } from '~/shared/models/monitoring.model';
import { executionOf, raceOf } from '~/shared/testing/execution';
import { infrastructureOf, metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { chartsOf, stubCharts } from '../time-chart/time-chart.stub';
import { InfrastructureSectionComponent } from './infrastructure-section.component';

/** A service with the values of its instances, its requests and their limits. */
const SERVICE = resourceOf({
  configurations: [
    {
      capturedAt: '2026-12-20T09:59:00Z',
      moment: 'BEFORE_LOAD',
      settings: [
        { id: 'cpu', label: 'CPU per instance', value: '2', unit: 'vCPU' },
        { id: 'concurrency', label: 'Requests at the same time', value: '200' },
        { id: 'minInstances', label: 'Minimum', value: '3' },
        { id: 'maxInstances', label: 'Maximum', value: '20' },
      ],
      readAgainAt: [],
    },
  ],
  executions: [
    {
      executionId: 'sustained-1',
      metrics: [
        metricOf({
          id: 'concurrency',
          unit: 'requests',
          setting: 'concurrency',
          overall: 36.7,
          highestMinute: 97.5,
        }),
        metricOf({
          id: 'concurrencyP99',
          unit: 'requests',
          setting: 'concurrency',
          kind: 'ESTIMATED',
          essential: false,
          highestMinute: 205,
        }),
        metricOf({
          id: 'instances',
          unit: 'instances',
          setting: 'maxInstances',
          overall: 4,
          highestMinute: 5,
        }),
        metricOf(),
        metricOf({
          id: 'answers2xx',
          unit: 'requests/s',
          essential: false,
          points: [
            { second: -30, value: 2 },
            { second: 30, value: 10 },
            { second: 90, value: 5 },
          ],
        }),
        metricOf({
          id: 'answers5xx',
          unit: 'requests/s',
          essential: false,
          points: [
            { second: -30, value: 0 },
            { second: 30, value: 0.05 },
            { second: 210, value: null },
          ],
        }),
      ],
    },
  ],
});

describe('InfrastructureSectionComponent', () => {
  beforeEach(() => stubCharts(ChartListComponent));

  function show(infrastructure: Infrastructure | null, execution = executionOf()) {
    const fixture = TestBed.createComponent(InfrastructureSectionComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.componentRef.setInput('infrastructure', infrastructure);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const resources = [...element.querySelectorAll('.resource')];
    return {
      fixture,
      element,
      text: wordsOf(element),
      resources,
      tables: resources.map((resource) => cellsOf(resource.querySelector('table')).slice(1)),
    };
  }
  const withResources = (...resources: InfrastructureResource[]) => infrastructureOf({ resources });

  it('shows average, highest sample, estimated percentile and limit of each measurement apart', () => {
    const { element, tables, text } = show(withResources(SERVICE));

    expect(cellsOf(element.querySelector('.resource table'))[0]).toEqual([
      'Metric',
      'Avg (full minutes)',
      'Max 1-min sample',
      'p99 (est.), max 1-min',
      'Configured',
    ]);
    expect(tables).toEqual([
      [
        ['CPU utilization', '41.3%', '63.5%', 'n/a', '2 vCPU per instance'],
        ['Instance count', '4', '5', 'n/a', '3 to 20'],
        ['Peak concurrency per instance', '36.7', '97.5', '205', '200'],
      ],
    ]);
    expect(text).toContain('Google has one value per minute, so a shorter peak stays invisible');
    expect(text).toMatch(/Avg covers only the 2 full minutes, \d\d:\d0:00 to \d\d:\d2:00\./);
    expect(text).toContain('Max is the highest 1-min value of the 2 minutes that touch');
    expect(text).toContain(
      'is estimated from groups of values, so it can lie slightly above a limit',
    );
  });

  it('draws the samples and the limits along the load, in a closed part', () => {
    const { fixture, element } = show(withResources(SERVICE));
    const charts = chartsOf(fixture);

    expect(
      charts.map((chart) => [chart.title(), ...chart.lines().map(({ label }) => label)]),
    ).toEqual([
      ['CPU utilization', 'Cloud Run service 1'],
      ['Instance count', 'Cloud Run service 1', 'Configured maximum'],
      ['Peak concurrency per instance', 'Avg of the instances', 'p99 (est.)', 'Configured maximum'],
    ]);
    // Every chart has the same axis, and a minute without a value stays a gap.
    expect(charts.map((chart) => chart.range())).toEqual(
      charts.map(() => ({ from: -60, to: 240 })),
    );
    expect(charts[0].lines()[0].points!.at(-1)).toEqual({ x: 90, y: null });
    expect(charts[0].sampleSeconds()).toBe(60);
    expect([...element.querySelectorAll('details')].map(({ open }) => open)).toEqual([false]);
  });

  it('counts the responses of Google before, during and after the load, and tells no data from zero', () => {
    const { element, text } = show(withResources(SERVICE));

    expect(cellsOf(element.querySelector('table.responses'))).toEqual([
      ['Status class', 'Pre-load', 'Benchmark', 'Post-load'],
      ['HTTP 2xx', '120', '900', 'No data'],
      ['HTTP 5xx', '0', '3', 'No data'],
    ]);
    expect(text).toContain('so they differ from the counts of Kronos');
  });

  it.each([
    ['OFF', 'does not read measurements from Google Cloud'],
    ['NOT_RECORDED', 'Not recorded'],
    ['NOT_SET_UP', 'trials and custom benchmarks do not'],
    ['NOT_APPROVED', 'no administrator had approved'],
    ['WITHDRAWN', 'approval was withdrawn'],
    ['WAITING', 'Waiting for the end of the run'],
    ['NO_LOAD', 'No load times recorded'],
    ['UNAVAILABLE', 'Google gave no usable measurement'],
  ] as const)('explains the state %s, without an empty table or chart', (status, words) => {
    const { element, text } = show(infrastructureOf({ status, resources: [] }));

    expect(text).toContain(words);
    expect(element.querySelector('table, details, .sampling')).toBeNull();
  });

  it('says when pending values are expected, and when the monitor does not run', () => {
    const pending = infrastructureOf({
      status: 'PENDING',
      pending: true,
      expectedAt: '2026-12-20T10:10:00Z',
      resources: [],
    });

    expect(show(pending).text).toMatch(/Expected about \d\d:10\./);
    expect(show({ ...pending, monitorRunning: false }).text).toContain(
      'The monitor of Kronos does not run at the moment.',
    );
  });

  it('gives the reason of a missing value instead of a number, and a limit that nobody set', () => {
    const database = resourceOf({
      type: 'CLOUD_SQL',
      label: 'Cloud SQL instance 1',
      status: 'PARTIAL',
      executions: [
        {
          executionId: 'sustained-1',
          metrics: [
            metricOf({
              id: 'connections',
              setting: 'maxConnections',
              overall: undefined,
              highestMinute: undefined,
              points: [],
              missing: 'NO_PERMISSION',
            }),
            metricOf({ id: 'memory', setting: null, overall: 0, highestMinute: 0 }),
          ],
        },
      ],
    });
    const { resources, tables } = show(
      infrastructureOf({ status: 'PARTIAL', resources: [database] }),
    );

    expect(wordsOf(resources[0].querySelector('.heading-row'))).toBe(
      'Cloud SQL instance 1 ?Some data missing',
    );
    expect(tables[0]).toEqual([
      ['Memory utilization', '0%', '0%', 'n/a'],
      ['Connections', 'No data. Kronos has no permission to read it', 'Default, not set'],
    ]);
  });

  it('says nothing about minutes when Google gave no value at all', () => {
    const missing = metricOf({
      missing: 'NO_PERMISSION',
      overall: null,
      highestMinute: null,
      points: [],
    });
    const resource = resourceOf({
      status: 'UNAVAILABLE',
      executions: [{ executionId: 'sustained-1', metrics: [missing] }],
    });
    const { element, text, tables } = show(
      infrastructureOf({ status: 'UNAVAILABLE', resources: [resource] }),
    );

    expect(tables[0][0][1]).toBe('No data. Kronos has no permission to read it');
    expect(element.querySelector('.sampling')).toBeNull();
    expect(text).not.toMatch(/No minute|0 minutes|helps to find a cause/);
  });

  it('says that a minute without a value is left out, only when there is one', () => {
    const note = (value: number | null) => {
      const points = [30, 90].map((second) => ({ second, value: second === 90 ? value : 40 }));
      const metrics = [metricOf({ points })];
      const { element } = show(
        withResources(resourceOf({ executions: [{ executionId: 'sustained-1', metrics }] })),
      );
      return wordsOf(element.querySelector('.sampling'));
    };

    expect(note(null)).toContain('A minute without a value from Google is left out.');
    expect(note(41)).not.toContain('left out');
  });

  it('explains a race without a full minute, and shows the highest sample only', () => {
    const metrics = [metricOf({ overall: null, points: [{ second: 10, value: 63.5 }] })];
    const resource = resourceOf({ executions: [{ executionId: 'race', metrics }] });
    const { tables, text } = show(
      infrastructureOf({ resources: [resource], executions: [] }),
      raceOf(),
    );

    expect(tables[0]).toEqual([
      ['CPU utilization', 'No full minute', '63.5%', '2 vCPU per instance'],
    ]);
    expect(text).toContain('No minute lies completely inside the measured load, so there is no');
    expect(text).toContain('Max is the value of the only minute that touches the benchmark.');
    expect(text).toContain('The minutes of a race also contain Seed and Audit');
  });

  it('shows several resources of the same kind, each by the name that the reader may see', () => {
    const named = {
      ...SERVICE,
      names: { projectId: 'p-1', name: 'parking-api', region: 'asia', revision: 'r-7' },
    };
    const second = { ...SERVICE, id: 'cloud-run-2', label: 'Cloud Run service 2' };
    const { fixture, resources, text } = show(withResources(named, second));

    expect(resources.map((one) => wordsOf(one.querySelector('.heading-row')))).toEqual([
      'parking-api Cloud Run service 1',
      'Cloud Run service 2',
    ]);
    expect(
      chartsOf(fixture).map((chart) => [chart.title(), chart.lines().map(({ label }) => label)]),
    ).toEqual([
      ['CPU utilization', ['parking-api', 'Cloud Run service 2']],
      ['Instance count', ['parking-api', 'Cloud Run service 2', 'Configured maximum']],
      [
        'Peak concurrency per instance: parking-api',
        ['Avg of the instances', 'p99 (est.)', 'Configured maximum'],
      ],
      [
        'Peak concurrency per instance: Cloud Run service 2',
        ['Avg of the instances', 'p99 (est.)', 'Configured maximum'],
      ],
    ]);
    // Project, region and revision are details, and stand in the appendix.
    expect(text).not.toMatch(/p-1|asia|r-7/);
  });

  it('warns when the configuration changed during the run', () => {
    const reading = (moment: 'BEFORE_LOAD' | 'AFTER_LOAD', value: string) => ({
      capturedAt: '2026-12-20T09:59:00Z',
      moment,
      settings: [{ id: 'cpu', label: 'CPU per instance', value, unit: 'vCPU' }],
      readAgainAt: [],
    });
    const changed = resourceOf({
      configurationChanged: true,
      configurations: [reading('BEFORE_LOAD', '1'), reading('AFTER_LOAD', '2')],
    });
    const { resources } = show(withResources(changed));

    expect(wordsOf(resources[0].querySelector('kronos-message'))).toContain(
      'The configuration changed during the run: CPU per instance: 1 vCPU → 2 vCPU.',
    );
  });

  it('leaves out an optional resource that nobody configured', () => {
    expect(show(infrastructureOf()).text).not.toContain('Redis');
  });

  it('shows a monitored Redis without data as missing data, which changes nothing else', () => {
    const redis = resourceOf({
      id: 'redis-1',
      type: 'REDIS',
      optional: true,
      label: 'Redis instance 1',
      status: 'UNAVAILABLE',
      executions: [
        {
          executionId: 'sustained-1',
          metrics: [metricOf({ id: 'clients', label: 'Clients', missing: 'NO_PERMISSION' })],
        },
      ],
    });
    const { resources } = show(withResources(resourceOf(), redis));

    const text = wordsOf(resources[1]);
    expect(text).toContain('Redis instance 1 ?No data');
    expect(text).toContain('No data. Kronos has no permission to read it');
    expect(text).toContain('changes neither the verdict nor the official record');
  });

  it.each([
    ['a required resource', { status: 'PARTIAL' }],
    ['a complete Redis', { type: 'REDIS', optional: true }],
    ['Redis in a run whose record still needs it', { type: 'REDIS', status: 'UNAVAILABLE' }],
  ] as const)('does not call missing data harmless for %s', (_, changes) => {
    const { text } = show(withResources(resourceOf(changes)));

    expect(text).not.toContain('Monitoring this resource is optional');
  });

  it('shows what the collector calls essential of a kind of resource that it does not know', () => {
    const queue = resourceOf({
      type: 'PUBSUB' as InfrastructureResource['type'],
      label: 'Queue 1',
      configurations: [],
      executions: [
        {
          executionId: 'sustained-1',
          metrics: [
            metricOf({
              id: 'backlog',
              label: 'Messages waiting',
              unit: 'messages',
              setting: null,
              overall: 12,
              highestMinute: 1_250,
            }),
            metricOf({ id: 'bytes', label: 'Bytes', essential: false }),
          ],
        },
      ],
    });

    expect(show(withResources(queue)).tables[0]).toEqual([
      ['Messages waiting', '12 messages', '1,250 messages', 'n/a'],
    ]);
  });

  it('asks for another collection only where the portal allows it', () => {
    const { fixture, element } = show(infrastructureOf());
    expect(element.querySelector('.state button')).toBeNull();

    let asked = 0;
    fixture.componentInstance.collectAgain.subscribe(() => asked++);
    fixture.componentRef.setInput('infrastructure', infrastructureOf({ collectable: true }));
    fixture.detectChanges();
    element.querySelector<HTMLButtonElement>('.state button')!.click();
    expect(asked).toBe(1);
  });
});

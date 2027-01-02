import { TestBed } from '@angular/core/testing';
import { GeneratorSample, Infrastructure } from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { executionOf, generatorOf, metricsOf } from '~/shared/testing/execution';
import { infrastructureOf, metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { chartsOf, stubCharts } from '../time-chart/time-chart.stub';
import { GeneratorSectionComponent } from './generator-section.component';

describe('GeneratorSectionComponent', () => {
  beforeEach(() => stubCharts(ChartListComponent));

  function show(
    changes: Partial<ExecutionResult> = {},
    infrastructure: Infrastructure | null = null,
  ) {
    const fixture = TestBed.createComponent(GeneratorSectionComponent);
    fixture.componentRef.setInput(
      'execution',
      executionOf({ generator: generatorOf(), ...changes }),
    );
    fixture.componentRef.setInput('infrastructure', infrastructure);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      element,
      text: wordsOf(element),
      conclusion: element.querySelector('.conclusion')!,
      usage: cellsOf(element.querySelector('kronos-usage-table table')),
      facts: [...element.querySelectorAll('.fact-row > div')].map(wordsOf),
    };
  }
  const missing = (submitted: number) =>
    metricsOf({ scheduled: 10_000, submitted, dropped: 10_000 - submitted });

  it('says that no sign of a limit proves nothing', () => {
    const { conclusion } = show();

    expect(conclusion.getAttribute('data-kind')).toBe('info');
    expect(wordsOf(conclusion)).toBe(
      'No sign of a limit on the side of Kronos, which does not prove that there was none.',
    );
  });

  it('warns about a possible limit with a large shortfall, and names no cause', () => {
    const { conclusion } = show({ metrics: missing(9_500) });

    expect(conclusion.getAttribute('data-kind')).toBe('warning');
    expect(wordsOf(conclusion.querySelector('.heading'))).toBe(
      'Possible limit on the side of Kronos',
    );
    const text = wordsOf(conclusion);
    expect(text).toContain('k6 dropped 500 iterations in the whole test, warm-up included');
    expect(text).toContain('It had allocated 120 of at most 400.');
    expect(text).toContain('can be the cause: these numbers do not show which');
  });

  it('keeps the same finding without a warning while less than 5% is missing', () => {
    const { conclusion } = show({ metrics: missing(9_501) });

    expect(conclusion.getAttribute('data-kind')).toBe('info');
    expect(wordsOf(conclusion)).toContain('Possible limit on the side of Kronos. k6 dropped 499');
  });

  it('separates the average of the measured load from the highest second of the whole test', () => {
    const { usage } = show();

    expect(usage).toEqual([
      ['Metric', 'Avg (measured load)', 'Max 1-s sample (whole k6 run)', 'Configured'],
      ['CPU utilization, k6', '41.0%', '71.5%', '6 processors'],
      ['CPU utilization, machine', '30.0%', '55.5%', 'n/a'],
      ['Memory, k6', 'n/a', '640 MB', 'n/a'],
      ['Memory utilization, machine', '20.0%', '21.0%', 'n/a'],
      ['Virtual users, allocated', 'n/a', '120', '100 prepared, max 400'],
      ['Open connections', 'n/a', '12', 'n/a'],
    ]);
  });

  it('shows the network of the load generator, and the kinds of failed requests', () => {
    expect(show().facts).toEqual([
      'Failed connections 0',
      'TCP segments retransmitted 5 (0.5%)',
      'Traffic 5 MB received, 2.5 MB sent',
      'Requests without a usable response None',
    ]);
    const network = { ...generatorOf().network!, sentSegments: 900_000, retransmittedSegments: 1 };
    expect(show({ generator: generatorOf({ network }) }).facts[1]).toBe(
      'TCP segments retransmitted 1 (0.00011%)',
    );
    const { facts, conclusion } = show({
      generator: generatorOf({ transportErrors: { TIMEOUT: 1_200, CONNECTION: 3 } }),
    });
    expect(facts.at(-1)).toBe(
      'Requests without a usable response timeout 1,200, connection failed 3',
    );
    expect(wordsOf(conclusion)).toContain(
      'Requests without a usable response in the whole test, warm-up included: timeout 1,200, connection failed 3. The network, Kronos or the application can be the cause',
    );
  });

  it('says that these counts are of the whole test, unlike those of the measured load', () => {
    const noteOf = (network: NonNullable<ExecutionResult['generator']>['network']) =>
      wordsOf(show({ generator: generatorOf({ network }) }).element.querySelector('.note'));

    expect(noteOf(generatorOf().network)).toBe(
      'Requests without a usable response, connections, TCP segments and traffic are counted in the whole test, warm-up included, not only in the measured load.',
    );
    expect(noteOf(undefined)).toBe(
      'Requests without a usable response are counted in the whole test, warm-up included, not only in the measured load.',
    );
  });

  it('says what an older result did not record, never zero', () => {
    const old = {
      k6ExitCode: 0,
      peakCpuPercent: 50,
      peakMemoryMegabytes: 300,
      availableProcessors: null,
    };
    const { usage, facts } = show({ generator: old });

    expect(usage.slice(1)).toEqual([
      ['CPU utilization, k6', 'Not recorded', '50.0%', 'n/a'],
      ['CPU utilization, machine', 'Not recorded', 'Not recorded', 'n/a'],
      ['Memory, k6', 'n/a', '300 MB', 'n/a'],
      ['Memory utilization, machine', 'Not recorded', 'Not recorded', 'n/a'],
      ['Virtual users, allocated', 'n/a', 'Not recorded', '100 prepared, max 400'],
    ]);
    expect(facts).toEqual([
      'Network Not recorded',
      'Requests without a usable response Kinds not recorded',
    ]);
  });

  it('says so when nothing was recorded', () => {
    const { element, conclusion } = show({ generator: null, metrics: null });

    expect(wordsOf(conclusion)).toBe('Nothing is recorded about the load generator.');
    expect(element.querySelector('table, details')).toBeNull();
  });

  describe('with the machine of Kronos as Google sees it', () => {
    const measured = (metrics = [metricOf({ id: 'natDrops', overall: 0 })]) =>
      infrastructureOf({
        kronos: resourceOf({
          id: 'kronos-vm',
          type: 'KRONOS_VM',
          executions: [{ executionId: 'sustained-1', metrics }],
        }),
      });
    const dropsIn = (infrastructure: Infrastructure | null) =>
      show({}, infrastructure).facts.find((fact) => fact.includes('Cloud NAT'));

    it('tells a real zero, a missing value and no measurement of dropped packets apart', () => {
      expect(dropsIn(measured())).toBe(
        'Packets dropped by Cloud NAT 0 in all minutes that touch the benchmark',
      );
      const lost = metricOf({ id: 'natDrops', overall: undefined, missing: 'NO_DATA' });
      expect(dropsIn(measured([lost]))).toBe(
        'Packets dropped by Cloud NAT No data: Google has no measurement for this time. This is not zero.',
      );
      expect(dropsIn(measured([metricOf()]))).toBeUndefined();
      expect(dropsIn(null)).toBeUndefined();
    });

    it('shows the sum of the dropped packets once, and never as an average', () => {
      const drops = metricOf({
        id: 'natDrops',
        label: 'Packets dropped by Cloud NAT',
        unit: 'packets',
        setting: null,
        aggregation: 'TOTAL',
        overall: 12,
        highestMinute: 9,
      });
      const { element, facts } = show({}, measured([metricOf(), drops]));

      expect(facts).toContain(
        'Packets dropped by Cloud NAT 12 in all minutes that touch the benchmark',
      );
      expect(cellsOf(element.querySelector('details kronos-usage-table table'))).toEqual([
        ['Metric', 'Avg (full minutes)', 'Max 1-min sample', 'Configured'],
        ['CPU utilization', '41.3%', '63.5%', '2 vCPU per instance'],
        ['Packets dropped by Cloud NAT', 'n/a', '9 packets', 'n/a'],
      ]);
    });

    it('warns about dropped packets, whatever the shortfall is', () => {
      const { conclusion } = show({}, measured([metricOf({ id: 'natDrops', overall: 1_500 })]));

      expect(conclusion.getAttribute('data-kind')).toBe('warning');
      expect(wordsOf(conclusion)).toContain('dropped 1,500 packets in the minutes that touch');
    });

    it('shows nothing that looks like an answer of Google before there is one', () => {
      const waiting = infrastructureOf({
        status: 'PENDING',
        pending: true,
        kronos: resourceOf({ id: 'kronos-vm', type: 'KRONOS_VM', executions: [] }),
      });

      expect(show({}, waiting).text).not.toMatch(/Cloud NAT|measured by Google/);
      expect(show({}, measured([metricOf()])).text).toContain(
        'The machine of Kronos, measured by Google',
      );
    });
  });

  it('draws what was recorded every second, and no chart for what was not', () => {
    const sample = (values: Partial<GeneratorSample>): GeneratorSample => ({
      at: 0,
      machineCpuPercent: null,
      machineMemoryPercent: null,
      k6CpuPercent: null,
      k6MemoryMegabytes: null,
      receivedBytes: null,
      sentBytes: null,
      retransmittedSegments: null,
      failedConnections: null,
      connections: null,
      ...values,
    });
    const [recorded] = infrastructureOf().executions;
    const generator = [
      { second: -5, values: sample({ machineCpuPercent: 12, k6CpuPercent: 8 }) },
      { second: 0, values: sample({ machineCpuPercent: 48, receivedBytes: 27_800_000 }) },
    ];
    const { fixture } = show({}, infrastructureOf({ executions: [{ ...recorded, generator }] }));

    expect(chartsOf(fixture).map((chart) => [chart.title(), chart.unit(), chart.lines()])).toEqual([
      [
        'CPU utilization of the load generator',
        '%',
        [
          {
            label: 'Machine',
            colour: 0,
            points: [
              { x: -5, y: 12 },
              { x: 0, y: 48 },
            ],
          },
          {
            label: 'k6',
            colour: 1,
            points: [
              { x: -5, y: 8 },
              { x: 0, y: null },
            ],
          },
        ],
      ],
      [
        'Network throughput of the load generator',
        'MB/s',
        [
          {
            label: 'Received',
            colour: 0,
            points: [
              { x: -5, y: null },
              { x: 0, y: 27.8 },
            ],
          },
        ],
      ],
    ]);
  });
});

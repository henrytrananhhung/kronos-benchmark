import { Component, input } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Infrastructure } from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { infrastructureOf, metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { ChartLine, TimeChartComponent } from '../time-chart/time-chart.component';
import { InfrastructureSectionComponent } from './infrastructure-section.component';

@Component({
  selector: 'kronos-time-chart',
  template: '[{{ title() }}|{{ load() }}|{{ range()?.from }}..{{ range()?.to }}|{{ shown() }}]',
})
class ChartStubComponent {
  readonly title = input<string>();
  readonly unit = input<string>();
  readonly lines = input<ChartLine[]>([]);
  readonly load = input<number>();
  readonly range = input<{ from: number; to: number }>();
  protected readonly shown = () =>
    this.lines()
      .map(({ label, colour, points }) => `${label}#${colour}:${String(points?.map(({ y }) => y))}`)
      .join(';');
}

const EXECUTION = {
  workload: { id: 'sustained-1', type: 'SUSTAINED', maxVUs: 4_000 },
  metrics: { scheduled: 100, submitted: 100, dropped: 0 },
  generator: {
    k6ExitCode: 0,
    peakCpuPercent: 71.5,
    peakMemoryMegabytes: 640,
    availableProcessors: 6,
    averageCpuPercent: 41,
    peakVUs: 12,
    network: {
      receivedBytes: 5_000_000,
      sentBytes: 2_500_000,
      sentSegments: 1_000,
      retransmittedSegments: 5,
      failedConnections: 0,
      peakConnections: 12,
    },
    transportErrors: {},
  },
} as unknown as ExecutionResult;

describe('InfrastructureSectionComponent', () => {
  function show(infrastructure: Infrastructure | null, execution = EXECUTION) {
    TestBed.overrideComponent(InfrastructureSectionComponent, {
      remove: { imports: [TimeChartComponent] },
      add: { imports: [ChartStubComponent] },
    });
    const fixture = TestBed.createComponent(InfrastructureSectionComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.componentRef.setInput('infrastructure', infrastructure);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return { fixture, element, text: element.textContent.replace(/\s+/g, ' ') };
  }

  it('shows configured, average and highest values with their kind, and charts along the load', () => {
    const { element, text } = show(infrastructureOf());

    expect(text).toContain('Collected');
    expect(text).toContain('CPU per instance 2 vCPU');
    expect(text).toContain('CPU allocation only during requests');
    expect(text).toContain('Read before the load');
    expect(element.querySelector('.resource')!.textContent.replace(/\s+/g, ' ')).toContain(
      'Highest sampled minute:CPU per instance, mean 63.5%',
    );
    const cells = [...element.querySelectorAll('details tbody td')]
      .slice(0, 4)
      .map((cell) => cell.textContent.trim());
    expect(cells).toEqual(['41.3%', '63.5%', '2 vCPU', 'Observed, average']);
    // A minute without a value stays a gap.
    expect(text).toContain(
      '[CPU, mean of the instances|180|-30..180|Cloud Run service 1#0:2,63.5,]',
    );
    expect([...element.querySelectorAll('details')].some(({ open }) => open)).toBe(false);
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
  ] as const)('explains the state %s and still shows the load generator', (status, words) => {
    const { text } = show(infrastructureOf({ status, resources: [] }));
    expect(text).toContain(words);
    expect(text).toContain('41% on average, 71.5% in its highest second');
    expect(text).toContain('Configured: at most 4,000. Observed: 12 at most');
    expect(text).toContain('5 TCP segments sent again (0.5%)');
    expect(text).toContain('which does not prove that there was none');
  });

  it('says when pending values are expected, and when the monitor does not run', () => {
    const pending = infrastructureOf({
      status: 'PENDING',
      pending: true,
      expectedAt: '2026-12-20T10:10:00Z',
      kronos: resourceOf({ id: 'kronos-vm', type: 'KRONOS_VM', executions: [] }),
    });
    const { text } = show(pending);
    expect(text).toMatch(/Expected about \d\d:10\./);
    // Nothing may look like an answer of Google before there is one.
    expect(text).not.toContain('Packets dropped by Cloud NAT');
    expect(text).not.toContain('The computer of Kronos, measured by Google');
    TestBed.resetTestingModule();
    expect(show({ ...pending, monitorRunning: false }).text).toContain(
      'The monitor of Kronos does not run at the moment',
    );
  });

  it('gives the reason of a missing value instead of a number', () => {
    const { text } = show(
      infrastructureOf({
        status: 'PARTIAL',
        resources: [
          resourceOf({
            type: 'CLOUD_SQL',
            label: 'Cloud SQL instance 1',
            configurations: [
              {
                capturedAt: '2026-12-20T10:20:00Z',
                moment: 'AFTER_LOAD',
                settings: [],
                readAgainAt: [],
              },
            ],
            executions: [
              {
                executionId: 'sustained-1',
                metrics: [
                  metricOf({
                    id: 'connections',
                    label: 'Connections',
                    setting: 'maxConnections',
                    overall: undefined,
                    highestMinute: undefined,
                    points: [],
                    missing: 'NO_PERMISSION',
                  }),
                ],
              },
            ],
          }),
        ],
      }),
    );
    expect(text).toContain('Not available: Kronos has no permission to read it');
    expect(text).toContain('Default of Cloud SQL, not set');
    expect(text).toContain('Here it was read only after the load');
  });

  it('explains a race without a full minute, and shows the highest minute only', () => {
    const { text } = show(
      infrastructureOf({
        resources: [
          resourceOf({
            executions: [{ executionId: 'race', metrics: [metricOf({ overall: null })] }],
          }),
        ],
        executions: [],
      }),
      { ...EXECUTION, workload: { ...EXECUTION.workload, id: 'race', type: 'RACE' } },
    );
    expect(text).toContain('No full minute');
    expect(text).toContain('63.5%');
    expect(text).toContain(
      'The minutes of a race also contain Seed and Audit, so they cannot show its burst',
    );
    expect(text).not.toContain('0 minutes');
  });

  it('shows names only when the portal sent them, and keeps latency apart', () => {
    const latency = metricOf({
      id: 'latencyP95',
      label: 'Latency, p95',
      group: 'LATENCY',
      unit: 'ms',
      setting: null,
      kind: 'ESTIMATED',
    });
    const resource = resourceOf({
      names: { projectId: 'p-1', name: 'parking-api', region: 'asia', revision: 'r-7' },
      executions: [{ executionId: 'sustained-1', metrics: [metricOf(), latency] }],
      configurationChanged: true,
      configurations: [
        {
          capturedAt: '2026-12-20T09:59:00Z',
          moment: 'BEFORE_LOAD',
          settings: [{ id: 'cpu', label: 'CPU per instance', value: '1', unit: 'vCPU' }],
          readAgainAt: ['2026-12-20T10:00:00Z', '2026-12-20T10:04:30Z'],
        },
        {
          capturedAt: '2026-12-20T10:05:00Z',
          moment: 'DURING_LOAD',
          settings: [{ id: 'cpu', label: 'CPU per instance', value: '2', unit: 'vCPU' }],
          readAgainAt: [],
        },
        {
          capturedAt: '2026-12-20T10:10:00Z',
          moment: 'AFTER_LOAD',
          settings: [{ id: 'cpu', label: 'CPU per instance', value: '1', unit: 'vCPU' }],
          readAgainAt: [],
        },
      ],
    });
    const { element, text } = show(infrastructureOf({ resources: [resource] }));
    expect(text).toContain('Cloud Run service 1 · project p-1 · asia · revision r-7');
    expect(text).toContain('CPU per instance: 1 vCPU → 2 vCPU; CPU per instance: 2 vCPU → 1 vCPU');
    expect(text).toContain('(read again unchanged 2 times, last at');
    expect(element.querySelector('.resource')!.textContent).not.toContain('Latency');
    expect([...element.querySelectorAll('details')].at(-1)!.textContent).toContain(
      'Not the answer times of this report',
    );
  });

  it('says that Redis is not monitored, without a claim about its use', () => {
    expect(show(infrastructureOf()).text).toContain(
      'Memorystore for Redis: monitoring not enabled. It is optional. This report does not say whether the application uses Redis.',
    );
  });

  it('warns about missing Redis measurements, which change nothing else', () => {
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
    const { element, text } = show(infrastructureOf({ resources: [resourceOf(), redis] }));

    const warning = element.querySelector('.resource kronos-message[data-kind="warning"]')!;
    expect(warning.textContent).toContain('changes neither the result nor the official record');
    expect(text).toContain('Clients not available (Kronos has no permission to read it)');
    expect(text).not.toContain('monitoring not enabled');
  });

  it.each([
    ['a required resource', { status: 'PARTIAL' }],
    ['a complete Redis', { type: 'REDIS', optional: true }],
    ['Redis in a run whose record still needs it', { type: 'REDIS', status: 'UNAVAILABLE' }],
  ] as const)('gives no such warning for %s', (_, changes) => {
    const { element } = show(infrastructureOf({ resources: [resourceOf(changes)] }));
    expect(element.querySelector('.resource kronos-message')).toBeNull();
  });

  it('shows no number below zero: a time before the load has words, a wrong value is named', () => {
    const generator = {
      ...EXECUTION.generator!,
      k6ExitCode: -1,
      availableProcessors: -6,
      peakCpuPercent: -3,
      averageCpuPercent: -2.5,
      network: { ...EXECUTION.generator!.network!, receivedBytes: -7, retransmittedSegments: -1 },
      transportErrors: { TIMEOUT: -4 },
    };
    const { element, text } = show(
      infrastructureOf({
        resources: [
          resourceOf({
            executions: [
              {
                executionId: 'sustained-1',
                metrics: [
                  metricOf({
                    overall: -4,
                    highestMinute: -2,
                    points: [{ second: -30, value: -5 }],
                  }),
                  metricOf({ id: 'answers5xx', points: [{ second: -90, value: -1 }] }),
                ],
              },
            ],
          }),
        ],
      }),
      { ...EXECUTION, generator },
    );
    expect(text).toContain('30 before');
    expect(text).toContain('Invalid measurement');
    // The replaced chart shows its raw input, which the real one leaves out.
    element.querySelectorAll('kronos-time-chart').forEach((chart) => chart.remove());
    expect(element.textContent).not.toMatch(/[-−]\d/);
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

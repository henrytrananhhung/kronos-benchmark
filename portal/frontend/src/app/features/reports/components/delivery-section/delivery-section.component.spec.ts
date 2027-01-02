import { TestBed } from '@angular/core/testing';
import { ExecutionResult, Metrics } from '~/shared/models/result.model';
import {
  checkOf,
  executionOf,
  metricsOf,
  operationMetricsOf,
  raceOf,
  seriesOf,
} from '~/shared/testing/execution';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { chartsOf, stubCharts } from '../time-chart/time-chart.stub';
import { DeliverySectionComponent } from './delivery-section.component';

describe('DeliverySectionComponent', () => {
  beforeEach(() => stubCharts(DeliverySectionComponent));

  function show(execution: ExecutionResult, explained = true) {
    const fixture = TestBed.createComponent(DeliverySectionComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.componentRef.setInput('explained', explained);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return {
      element,
      charts: chartsOf(fixture),
      stages: cellsOf(element.querySelector('table.load')).map((row) => row.slice(0, -1)),
      facts: [...element.querySelectorAll('.fact-row > div')].map(wordsOf),
    };
  }
  const reported = (metrics: Partial<Metrics>) =>
    executionOf({
      checks: [checkOf('performance.load-delivered', { status: 'REPORTED' })],
      metrics: metricsOf(metrics),
    });

  it('counts planned, sent, unanswered, completed and business results apart', () => {
    const outcomes = { SUCCESS: 700, REJECTED: 200, PENDING: 50, TECHNICAL_ERROR: 20, UNKNOWN: 10 };
    const { stages } = show(
      reported({
        scheduled: 1_000,
        submitted: 980,
        dropped: 20,
        total: operationMetricsOf(980, outcomes),
        series: seriesOf(10, () => ({ scheduled: 100, submitted: 98, completed: 90 })),
      }),
    );

    expect(stages).toEqual([
      ['Stage', 'Requests', '% of planned', 'Avg req/s'],
      ['Planned', '1,000', '100.00%', '100.0'],
      ['Sent', '980', '98.00%', '98.0'],
      ['No response', '10', '1.00%', '1.0'],
      ['Completed', '970', '97.00%', '97.0'],
      ['Business result', '900', '90.00%', '90.0'],
    ]);
  });

  it('keeps the shortfall of the measured load apart from the dropped iterations of the whole test', () => {
    const { facts, stages } = show(
      reported({ scheduled: 270_000, submitted: 268_942, dropped: 1_072 }),
    );

    expect(stages[2].slice(0, 3)).toEqual(['Sent', '268,942', '99.61%']);
    expect(facts[0]).toBe('Not sent 1,058 (0.39% of planned)');
    expect(facts.at(-1)).toBe('Dropped k6 iterations 1,072 in the whole test, warm-up included');
  });

  it('never claims the whole load while one request is missing', () => {
    const { element, facts, stages } = show(
      reported({ scheduled: 270_000, submitted: 269_999, dropped: 1 }),
    );

    expect(stages[2].slice(0, 3)).toEqual(['Sent', '269,999', '99.9996%']);
    expect(facts[0]).toBe('Not sent 1 (0.0004% of planned)');
    expect(element.querySelector('.shortfall-tag')).toBeNull();
  });

  it('marks a shortfall from exactly 5% on', () => {
    const tag = (submitted: number) =>
      show(reported({ scheduled: 1_000, submitted })).element.querySelector('.shortfall-tag');

    expect(tag(951)).toBeNull();
    expect(wordsOf(tag(950))).toBe('Shortfall');
  });

  it('shows one request less than 5% as less than 5%', () => {
    const at = (submitted: number) => {
      const { stages, facts } = show(reported({ scheduled: 270_000, submitted }));
      return [stages[2][2], facts[0]];
    };

    expect(at(256_501)).toEqual(['95.0004%', 'Not sent 13,499 (4.9996% of planned)']);
    expect(at(256_500)).toEqual(['95.00%', 'Not sent 13,500 (5.00% of planned)']);
  });

  it('shows where the load fell behind most, and nothing of it when everything was sent', () => {
    const series = seriesOf(30, (second) => ({
      submitted: second === 14 ? 5 : second >= 10 && second < 20 ? 9 : 10,
    }));
    const { facts } = show(reported({ scheduled: 300, submitted: 286, dropped: 14, series }));
    expect(facts).toContain('Lowest 10 seconds 86.00% sent, 10 to 20 s');
    expect(facts).toContain('Lowest second 50.00% sent, second 14');

    const almost = seriesOf(20, () => ({ scheduled: 1_481, submitted: 1_407 }));
    expect(show(reported({ submitted: 190, series: almost })).facts.slice(1, 3)).toEqual([
      'Lowest 10 seconds 95.003% sent, 0 to 10 s',
      'Lowest second 95.003% sent, second 0',
    ]);

    const whole = show(reported({ scheduled: 300, submitted: 300, series })).facts;
    expect(whole).toEqual([
      'Not sent 0',
      'Dropped k6 iterations 0 in the whole test, warm-up included',
    ]);
  });

  it('says why more requests are completed than the throughput contains', () => {
    const late = show(
      executionOf({
        metrics: metricsOf({ series: seriesOf(20, (at) => ({ completed: at ? 10 : 7 })) }),
      }),
    );
    expect(wordsOf(late.element.querySelector('.note'))).toContain(
      '3 of the completed requests got their response after the load had ended',
    );
    expect(show(executionOf()).element.querySelector('.note')).toBeNull();
  });

  it('draws the plan as a dashed line beside what was sent and completed', () => {
    const timing = {
      loadStartedAt: '2026-12-20T09:59:50Z',
      measuredFrom: '2026-12-20T10:00:00Z',
      measuredTo: '2026-12-20T10:00:20Z',
      loadEndedAt: '2026-12-20T10:00:21Z',
    };
    const [chart] = show(executionOf({ timing })).charts;

    expect(chart.title()).toBe('Throughput per second');
    expect(chart.lines().map(({ label, target }) => `${label}${target ? ', dashed' : ''}`)).toEqual(
      ['Planned, dashed', 'Sent', 'Completed'],
    );
    expect(chart.load()).toBe(20);
    expect(chart.start()).toBe(timing.measuredFrom);
    expect(chart.alone()).toBe(true);
  });

  it('does not call the line of the seconds "Completed" when requests got no response', () => {
    const total = operationMetricsOf(200, { SUCCESS: 180, UNKNOWN: 20 });
    const { element, charts } = show(executionOf({ metrics: metricsOf({ total }) }));

    expect(charts[0].title()).toBe('Requests per second');
    expect(charts[0].lines().map(({ label }) => label)).toEqual(['Planned', 'Sent', 'Ended']);
    expect(wordsOf(element.querySelector('.note'))).toBe(
      'Ended also counts the 20 requests without a response: the numbers of a second do not tell them apart.',
    );
  });

  it('has the spread of the start for a race, and neither a rate nor a chart', () => {
    const { stages, facts, charts } = show(raceOf());

    expect(stages[0]).toEqual(['Stage', 'Requests', '% of planned']);
    expect(facts[1]).toMatch(/^Start spread 213 ms between the first and the last request/);
    expect(charts).toEqual([]);
  });

  it('shows the checks of the load as reported, and explains itself only once', () => {
    const { element } = show(reported({}), false);

    expect(wordsOf(element.querySelector('.requirement > summary'))).toMatch(
      /^Delivery and handling of the load .*1 reported, not judged$/,
    );
    expect(element.querySelector('.intro')).toBeNull();
  });

  it('invents no numbers for a load that was not finished', () => {
    const { element } = show(executionOf({ metrics: null }));

    expect(wordsOf(element)).toBe(
      'Workload delivery No measurements: the load was not finished, or its numbers could not be used.',
    );
  });
});

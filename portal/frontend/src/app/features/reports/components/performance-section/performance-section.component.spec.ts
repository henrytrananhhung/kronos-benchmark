import { TestBed } from '@angular/core/testing';
import {
  Completion,
  ExecutionResult,
  Metrics,
  OperationMetrics,
} from '~/shared/models/result.model';
import {
  executionOf,
  metricsOf,
  operationMetricsOf,
  raceOf,
  seriesOf,
} from '~/shared/testing/execution';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { chartsOf, stubCharts } from '../time-chart/time-chart.stub';
import { PerformanceSectionComponent } from './performance-section.component';

describe('PerformanceSectionComponent', () => {
  beforeEach(() => stubCharts(ChartListComponent));

  function create(execution: ExecutionResult) {
    const fixture = TestBed.createComponent(PerformanceSectionComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.detectChanges();
    return fixture;
  }
  const show = (execution: ExecutionResult) => create(execution).nativeElement as HTMLElement;
  const withMetrics = (metrics: Partial<Metrics>) => executionOf({ metrics: metricsOf(metrics) });
  const rowsOf = (element: HTMLElement, table: string) =>
    cellsOf(element.querySelector(table)).slice(1);

  it('shows what became of the requests of each operation', () => {
    const outcomes = {
      SUCCESS: 80,
      REJECTED: 50,
      CAPACITY_ERROR: 4,
      TECHNICAL_ERROR: 3,
      UNKNOWN: 3,
    };
    const reserve = operationMetricsOf(140, outcomes);
    const element = show(withMetrics({ total: reserve, byOperation: { reserve } }));

    expect(cellsOf(element.querySelector('table.outcomes'))).toEqual([
      [
        'Operation',
        'Planned',
        'Sent',
        'Successful',
        'Expected refusals',
        'Error responses',
        'No response',
      ],
      ['Reservations', '140', '140', '80', '50', '7', '3'],
      // Planned and never sent is a gap of the delivery, not an operation outside the workload.
      ['Reading spaces', '40', '0', '0', '0', '0', '0'],
      ['Deposits', '20', '0', '0', '0', '0', '0'],
      ['All', '200', '140', '80', '50', '7', '3'],
    ]);
    expect(wordsOf(element)).toContain(
      'No response 3 of the sent requests ended with a failed or broken connection, or with a timeout.',
    );
  });

  it('separates an operation outside the workload, and a plan that an older result lacks', () => {
    const older = raceOf({ planned: undefined });

    expect(rowsOf(show(older), 'table.outcomes')).toEqual([
      ['Reservations', 'Not recorded', '1,000', '80', '920', '0', '0'],
      ['Reading spaces', 'Not part of this workload'],
      ['Deposits', 'Not part of this workload'],
      ['All', '1,000', '1,000', '80', '920', '0', '0'],
    ]);
  });

  it('shows an operation and a refusal that this version does not know as they are', () => {
    const reasons = {
      SOMETHING_NEW: 1,
      SPACE_TAKEN: 6,
      ALREADY_HAS_SPACE: 5,
      INSUFFICIENT_BALANCE: 4,
      BOOKING_CLOSED: 3,
      OTHER: 2,
    };
    const element = show(
      withMetrics({
        total: operationMetricsOf(200, { REJECTED: 21 }, { rejectionReasons: reasons }),
        byOperation: { refund: operationMetricsOf(29) },
      }),
    );

    expect(rowsOf(element, 'table.outcomes').map(([name]) => name)).toContain('refund');
    expect(wordsOf(element.querySelector('dl.facts'))).toContain(
      'Expected refusals space taken 6, already has a space 5, not enough money 4, booking closed 3, other reason 2, SOMETHING_NEW 1',
    );
  });

  describe('the HTTP status of errors', () => {
    const OUTCOMES = { SUCCESS: 197, CAPACITY_ERROR: 1, TECHNICAL_ERROR: 2 };
    function statuses(
      errorStatuses: OperationMetrics['errorStatuses'],
      changes: Partial<ExecutionResult> = {},
      outcomes: OperationMetrics['outcomes'] = operationMetricsOf(200, OUTCOMES).outcomes,
    ): string | null {
      const reserve = operationMetricsOf(200, outcomes, { errorStatuses });
      const metrics = metricsOf({ total: reserve, byOperation: { reserve } });
      const found = show(executionOf({ metrics, ...changes })).querySelector('.error-statuses');
      return found && wordsOf(found);
    }

    it('is counted for each operation, the most frequent first, apart from too much load', () => {
      const text = statuses({
        TECHNICAL_ERROR: { '404': 1, '500': 1 },
        CAPACITY_ERROR: { '503': 1 },
      });

      expect(text).toContain('Reservations: HTTP 404 1, HTTP 500 1, HTTP 503 (too much load) 1');
      expect(text).toContain('only in the logs of the application');
      expect(text).not.toContain('without a status');
    });

    it('is not recorded in an older result, and never shown as zero', () => {
      expect(statuses(undefined)).toContain('Not recorded in this older result');
    });

    it('says that accepted work failed later instead of inventing a status', () => {
      expect(statuses({})).toContain('3 without a status: accepted at first');
    });

    it('stays with the people who have a role on the application', () => {
      const text = statuses(undefined, { batchId: undefined });

      expect(text).toBe('Only people with a role on the application see the status.');
    });

    it('shows a count below zero as an invalid measurement', () => {
      expect(statuses({ TECHNICAL_ERROR: { '404': -2 } })).toContain(
        'HTTP 404 Invalid measurement',
      );
    });

    it('is left out of a run without errors', () => {
      expect(statuses(undefined, {}, operationMetricsOf(200).outcomes)).toBeNull();
    });
  });

  it('shows the latency as the worker calculated it, without averaging the operations', () => {
    const latency = (samples: number, ...[mean, p50, p95, p99, max]: number[]) => ({
      latency: { samples, min: 1, p50, p95, p99, max, mean },
    });
    const element = show(
      withMetrics({
        total: operationMetricsOf(13, {}, latency(13, 8.27, 7, 11, 14, 20)),
        byOperation: {
          reserve: operationMetricsOf(3, {}, latency(3, 2.5, 2, 3.25, 4, 1_005)),
          deposit: operationMetricsOf(10, {}, latency(10, 10, 9, 12, 15, 20)),
        },
      }),
    );

    expect(cellsOf(element.querySelector('table.latency'))).toEqual([
      ['Operation', 'Requests', 'Avg (ms)', 'p50 (ms)', 'p95 (ms)', 'p99 (ms)', 'Max (ms)'],
      ['Reservations', '3', '2.5', '2.0', '3.3', '4.0', '1,005.0'],
      ['Deposits', '10', '10.0', '9.0', '12.0', '15.0', '20.0'],
      ['All', '13', '8.3', '7.0', '11.0', '14.0', '20.0'],
    ]);
  });

  it('says "Not recorded" for a latency that an older result does not have', () => {
    const none = operationMetricsOf(200, {}, { latency: null });
    const old = { samples: 9, min: 1, p50: 2, p95: 3, p99: 4, max: 5 };
    const reserve = operationMetricsOf(9, {}, { latency: old });

    expect(
      rowsOf(show(withMetrics({ total: none, byOperation: { reserve } })), 'table.latency'),
    ).toEqual([
      ['Reservations', '9', 'Not recorded', '2.0', '3.0', '4.0', '5.0'],
      ['All', ...Array.from({ length: 6 }, () => 'Not recorded')],
    ]);
  });

  it('says what the latency measures: neither the opening of a connection nor a missing response', () => {
    const element = show(executionOf());
    expect(wordsOf(element)).toContain(
      'From sending a request to the end of its response, network included. Opening a connection (DNS, TCP, TLS) is not part of it.',
    );
    expect(element.querySelector('.unanswered')).toBeNull();
  });

  it('shows no latency of 0 ms for connections that failed, in the table and in the chart', () => {
    const latency = { samples: 200, min: 0, p50: 0, p95: 12, p99: 2_001, max: 2_001, mean: 46 };
    const none = { samples: 4, min: 0, p50: 0, p95: 0, p99: 0, max: 0, mean: 0 };
    const metrics = {
      total: operationMetricsOf(200, { SUCCESS: 90, UNKNOWN: 110 }, { latency }),
      byOperation: { deposit: operationMetricsOf(4, { UNKNOWN: 4 }, { latency: none }) },
      series: seriesOf(20, (second) => (second === 4 ? { p50: 0, p95: 0, p99: 9 } : {})),
    };
    const fixture = create(withMetrics(metrics));
    const element = fixture.nativeElement as HTMLElement;

    expect(rowsOf(element, 'table.latency')).toEqual([
      ['Deposits', '4', ...Array.from({ length: 5 }, () => 'No response')],
      ['All', '200', '46.0', 'No response', '12.0', '2,001.0', '2,001.0'],
    ]);
    expect(wordsOf(element.querySelector('.unanswered'))).toContain(
      'These values contain requests without a response (110)',
    );
    expect(
      chartsOf(fixture)[0]
        .lines()
        .map(({ values }) => values![4]),
    ).toEqual([null, null, 9]);
    expect(chartsOf(fixture)[0].lines()[0].values![5]).toBe(5);
  });

  it('shows the opening apart from the rest, so that a slow start is not spread over the load', () => {
    const series = seriesOf(30, (second) =>
      second < 10
        ? { submitted: 9, errors: second === 2 ? 4 : 0, p95: 900, p99: 1_250, outstanding: second }
        : { p95: 3, p99: second === 20 ? null : 4 },
    );

    expect(cellsOf(show(withMetrics({ series })).querySelector('table.opening'))).toEqual([
      [
        'Period',
        'Seconds',
        'Sent of planned',
        'Unexpected errors',
        'Highest p95 of a second (ms)',
        'Highest p99 of a second (ms)',
        'Most open operations',
      ],
      ['Opening', '0 to 10', '90 of 100', '4', '900.0', '1,250.0', '9'],
      ['Rest of the load', '10 to 30', '200 of 200', '0', '3.0', '4.0', '0'],
    ]);
  });

  it('explains a period with more sent than planned', () => {
    const noteOf = (submitted: number) => {
      const series = seriesOf(30, (second) => (second === 10 ? { submitted } : {}));
      return wordsOf(show(withMetrics({ series })));
    };

    expect(noteOf(11)).toContain('201 of 200');
    expect(noteOf(11)).toContain('so a period can have more sent than planned');
    expect(noteOf(10)).not.toContain('more sent than planned');
  });

  it('draws charts only for a load over time', () => {
    const [latency, open] = chartsOf(create(executionOf()));

    expect(latency.title()).toBe('Latency per second');
    expect(latency.lines().map(({ label }) => label)).toEqual(['p50', 'p95', 'p99']);
    expect(latency.logarithmic()).toBe(true);
    expect(open.title()).toBe('Open operations at the end of each second');
    expect(open.load()).toBe(20);

    const race = create(raceOf());
    expect(chartsOf(race)).toEqual([]);
    expect((race.nativeElement as HTMLElement).querySelector('table.opening')).toBeNull();
  });

  it('shows the prepared virtual users only where more operations were open', () => {
    const labels = (outstanding: number, changes: Partial<Metrics> = {}) => {
      const series = seriesOf(20, () => ({ outstanding }));
      const [, open] = chartsOf(create(withMetrics({ series, ...changes })));
      return open.lines().map(({ label }) => label);
    };

    expect(labels(100)).toEqual(['Open operations']);
    expect(labels(101)).toEqual(['Open operations', 'Virtual users prepared by Kronos']);
    // Work that is finished later stays open without a virtual user.
    expect(labels(101, { completion: later() })).toEqual(['Open operations']);
  });

  const NOTHING = { samples: 0, min: null, p50: null, p95: null, p99: null, max: null };
  function later(changes: Partial<Completion> = {}): Completion {
    const part = {
      accepted: 7_200,
      completed: 7_199,
      outstanding: 1,
      withoutTime: 2,
      latency: { samples: 7_197, min: 2_000, p50: 2_110, p95: 2_250, p99: 2_300, max: 2_400 },
    };
    return {
      total: part,
      byOperation: {
        reserve: part,
        deposit: { ...part, accepted: 1, completed: 0, latency: NOTHING },
      },
      openAtLoadEnd: 95,
      backlogGrowthPerSecond: 8.04,
      settled: true,
      settlementMillis: 4_200,
      clockUncertaintyMillis: 3,
      ...changes,
    };
  }

  it('shows when accepted work was finished, apart from the response times', () => {
    const total = operationMetricsOf(200, { SUCCESS: 199, PENDING: 1 });
    const element = show(withMetrics({ completion: later(), total }));
    const section = element.querySelector<HTMLElement>('.finished-later')!;

    expect(rowsOf(section, 'table')).toEqual([
      [
        'Reservations',
        '7,200',
        '7,199',
        '1',
        '2',
        'Not recorded',
        '2,110',
        '2,250',
        '2,300',
        '2,400',
      ],
      ['Deposits', '1', '0', '1', '2', 'No finished work with a usable time'],
      ['All', '7,200', '7,199', '1', '2', 'Not recorded', '2,110', '2,250', '2,300', '2,400'],
    ]);
    const note = wordsOf(section.querySelector('.note'));
    expect(note).toContain('Open when the load ended: 95.');
    expect(note).toContain(
      'Open work grew by 8.0 operations per second from minute 2 to minute 3.',
    );
    expect(note).toContain('reported that nothing is open 4.2 s after the load.');
    expect(note).toContain('compared to within 3 ms');
    expect(wordsOf(element.querySelector('table.outcomes thead'))).toContain('Not finished');
    expect(wordsOf(element.querySelector('table.outcomes thead'))).toContain(
      'Error responses, or failed later',
    );
    expect(wordsOf(element)).toContain('these times end at the acceptance');
    expect(wordsOf(element)).toContain(
      'Not finished 1 of the sent requests accepted, without a final outcome',
    );
    expect(wordsOf(section.querySelector('.intro'))).toBe(
      'From sending a request until the application had finished the accepted work, as its audit reports it.',
    );
  });

  it('says so when accepted work was never reported as finished, and invents no time', () => {
    const part = { accepted: 5, completed: 0, outstanding: 5, withoutTime: 0, latency: NOTHING };
    const completion = later({
      total: part,
      byOperation: { reserve: part },
      openAtLoadEnd: null,
      backlogGrowthPerSecond: null,
      settled: false,
      settlementMillis: null,
      clockUncertaintyMillis: null,
    });
    const section = show(withMetrics({ completion })).querySelector('.finished-later')!;

    expect(wordsOf(section.querySelector('.note'))).toBe(
      'The application never reported that nothing is open.',
    );
    expect(wordsOf(section)).not.toContain('0 ms');
  });

  it('adds nothing about later work to a result without it', () => {
    const element = show(executionOf());

    expect(element.querySelector('.finished-later')).toBeNull();
    expect(wordsOf(element)).not.toMatch(/Not finished|acceptance/);
  });

  it('invents no numbers for a load that was not finished', () => {
    expect(wordsOf(show(executionOf({ metrics: null })))).toBe(
      'Performance No measurements: the load was not finished, or its numbers could not be used.',
    );
  });
});

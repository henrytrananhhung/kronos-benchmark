import { TestBed } from '@angular/core/testing';
import { ExecutionResult, Latency, Metrics } from '~/shared/models/result.model';
import {
  checkOf,
  executionOf,
  metricsOf,
  operationMetricsOf,
  raceOf,
  seriesOf,
} from '~/shared/testing/execution';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { KeyFiguresComponent } from './key-figures.component';

const DELIVERED = checkOf('performance.load-delivered', { status: 'REPORTED' });

describe('KeyFiguresComponent', () => {
  function show(...executions: ExecutionResult[]) {
    const fixture = TestBed.createComponent(KeyFiguresComponent);
    const chosen: string[] = [];
    fixture.componentInstance.jump.subscribe((id) => chosen.push(id));
    fixture.componentRef.setInput('executions', executions);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const cards = [...element.querySelectorAll('.cards > div')].map(wordsOf);
    return { element, chosen, cards, rows: cellsOf(element.querySelector('table')) };
  }
  const sent = (submitted: number) =>
    executionOf({
      checks: [DELIVERED],
      metrics: metricsOf({ scheduled: 1_000, submitted, dropped: 1_000 - submitted }),
    });

  it('has four cards for a single workload, and no table', () => {
    const { cards, rows } = show(executionOf());

    expect(cards).toEqual([
      'Throughput 10.0 req/s completed per second, average of the measured 20 s',
      'Workload delivery 100.00% 200 of 200 planned requests sent, 0 not sent',
      'Latency, p95 20.0 ms p50 5.0 ms · p99 30.0 ms end to end',
      'Unexpected errors 0 0% of the sent requests',
    ]);
    expect(rows).toEqual([]);
  });

  it('never puts the configured rate beside the measured throughput', () => {
    const { workload } = executionOf();
    const { element } = show(executionOf({ workload: { ...workload, ratePerSecond: 1_500 } }));

    expect(wordsOf(element)).not.toMatch(/target|1,500/i);
  });

  it('shows the spread of the start instead of a throughput for a race', () => {
    const { cards } = show(raceOf());

    expect(cards[0]).toBe('Start spread 213 ms between the first and the last request of the race');
    expect(cards.join()).not.toContain('Throughput');
  });

  it('marks a shortfall from 5% on, and shows a smaller one only as a number', () => {
    const large = show(sent(950));
    expect(large.cards[1]).toBe(
      'Workload delivery 95.00% 950 of 1,000 planned requests sent, 50 not sent Shortfall',
    );

    const small = show(sent(951));
    expect(small.cards[1]).toContain('95.10% 951 of 1,000 planned requests sent, 49 not sent');
    expect(small.element.querySelector('.shortfall-tag')).toBeNull();
  });

  it('never shows a shortfall just below 5% as 5%, as a card and in the table', () => {
    const almost = executionOf({
      checks: [DELIVERED],
      metrics: metricsOf({ scheduled: 270_000, submitted: 256_501, dropped: 13_499 }),
    });

    expect(show(almost).cards[1]).toBe(
      'Workload delivery 95.0004% 256,501 of 270,000 planned requests sent, 13,499 not sent',
    );
    expect(show(raceOf(), almost).rows[2][4]).toBe('95.0004% 256,501 of 270,000');
  });

  it('names each status of the errors once, and when all of them came at the opening', () => {
    const errors = { SUCCESS: 190, CAPACITY_ERROR: 4, TECHNICAL_ERROR: 4, UNKNOWN: 2 };
    const errorStatuses = {
      CAPACITY_ERROR: { '503': 4 },
      TECHNICAL_ERROR: { '500': 3, '503': 1 },
    };
    const total = operationMetricsOf(200, errors, { errorStatuses });
    const card = (at: number) => {
      const series = seriesOf(20, (second) => ({ errors: second === at ? 10 : 0 }));
      return show(executionOf({ metrics: metricsOf({ total, series }) })).cards[3];
    };

    expect(card(4)).toBe(
      'Unexpected errors 10 5.0% of the sent requests, HTTP 503, HTTP 500 2 without a response all in the first 10 s',
    );
    expect(card(12)).not.toContain('first 10 s');
  });

  /** A connection that is refused ends at once, and the worker records it as ended after 0 ms. */
  const refused = (unanswered: number) => {
    const latency = { samples: 200, min: 0, p50: 0, p95: 20, p99: 30, max: 40 };
    const outcomes = { SUCCESS: 200 - unanswered, UNKNOWN: unanswered };
    const total = operationMetricsOf(200, outcomes, { latency });
    return executionOf({
      metrics: metricsOf({
        total,
        series: seriesOf(20, (at) => ({ completed: at === 19 ? 5 : 10 })),
      }),
    });
  };

  it('never presents requests without a response as completed throughput or as a latency', () => {
    expect(show(refused(200)).cards).toEqual([
      'Throughput 0.0 req/s completed per second, average of the measured 20 s not counted: 200 without a response',
      'Workload delivery 100.00% 200 of 200 planned requests sent, 0 not sent',
      'Latency, p95 No response p50 No response · p99 No response end to end including 200 without a response',
      'Unexpected errors 200 100.0% of the sent requests 200 without a response',
    ]);

    const some = show(refused(110)).cards;
    expect(some[0]).toContain('Throughput at least 4.3 req/s completed per second');
    expect(some[2]).toContain('Latency, p95 20.0 ms p50 No response · p99 30.0 ms');
  });

  it('marks them in the table of several workloads too, and explains them once below it', () => {
    const { element, rows } = show(raceOf(), refused(110));

    expect(rows[2].slice(3)).toEqual([
      'at least 4.3 req/s',
      '100.00% 200 of 200',
      '110 55.0% 110 without a response',
      'No response',
      '20.0 ms',
      '30.0 ms',
    ]);
    expect(wordsOf(element.querySelector('.note'))).toContain(
      'Requests without a response do not count in the throughput.',
    );
    expect(show(raceOf(), executionOf()).element.querySelector('.note')).toBeNull();
  });

  it('says that error responses count as completed, only when there are some', () => {
    const total = operationMetricsOf(200, { SUCCESS: 150, TECHNICAL_ERROR: 50 });
    const { cards } = show(executionOf({ metrics: metricsOf({ total }) }));

    expect(cards[0]).toBe(
      'Throughput 10.0 req/s completed per second, average of the measured 20 s error responses count as completed',
    );
    expect(show(refused(110)).cards[0]).not.toContain('error responses');
  });

  it('never shows 0% for a single error, as a card and in the table', () => {
    const outcomes = { SUCCESS: 269_999, TECHNICAL_ERROR: 1 };
    const one = executionOf({
      metrics: metricsOf({
        scheduled: 270_000,
        submitted: 270_000,
        total: operationMetricsOf(270_000, outcomes),
      }),
    });

    expect(show(one).cards[3]).toContain('Unexpected errors 1 0.00037% of the sent requests');
    expect(show(raceOf(), one).rows[2][5]).toBe('1 0.00037%');
  });

  it('compares several workloads in a table with a way to each of them, and averages nothing', () => {
    const failed = executionOf({
      verdict: 'FAIL',
      correctness: 'FAIL',
      workload: { ...executionOf().workload, id: 'sustained-2' },
      checks: [DELIVERED],
      metrics: metricsOf({ submitted: 180, dropped: 20 }),
    });
    const { element, rows, cards, chosen } = show(raceOf(), failed);

    expect(cards).toEqual([]);
    expect(rows.slice(1)).toEqual([
      [
        'race',
        '✓Pass',
        '✓Pass',
        'n/a, one burst',
        '100.00% 1,000 of 1,000',
        '0 0%',
        '5.0 ms',
        '20.0 ms',
        '30.0 ms',
      ],
      [
        'sustained-2',
        '✕Fail',
        '✕Fail',
        '10.0 req/s',
        '90.00% 180 of 200 Shortfall',
        '0 0%',
        '5.0 ms',
        '20.0 ms',
        '30.0 ms',
      ],
    ]);
    element.querySelectorAll<HTMLButtonElement>('tbody button')[1].click();
    expect(chosen).toEqual(['non-functional-sustained-2']);
  });

  it('invents no number for a load that was not finished, or for an older result', () => {
    const open = executionOf({ metrics: null, correctness: undefined });

    expect(wordsOf(show(open).element)).toContain('No measurements: the load was not finished');
    expect(show(raceOf(), open).rows[2]).toEqual([
      'sustained-1',
      '✓Pass',
      'Not recorded',
      'No measurements',
    ]);
    const total = operationMetricsOf(200, {}, { latency: null });
    const { cards } = show(executionOf({ metrics: metricsOf({ total, series: [] }) }));
    expect(cards[0]).toBe('Throughput Not recorded');
    expect(cards[2]).toContain('Latency, p95 Not recorded p50 not recorded · p99 not recorded');
  });

  describe('of an application that finishes work later', () => {
    const NOTHING = { samples: 0, min: null, p50: null, p95: null, p99: null, max: null };
    const later = (
      latency: Latency = { samples: 20, min: 1, p50: 900, p95: 4_250, p99: 5_000, max: 6_000 },
      changes: Partial<Metrics> = {},
    ) => {
      const part = { accepted: 20, completed: 20, outstanding: 0, withoutTime: 0, latency };
      const completion = {
        total: part,
        byOperation: { deposit: part },
        openAtLoadEnd: 0,
        backlogGrowthPerSecond: null,
        settled: true,
        settlementMillis: 100,
        clockUncertaintyMillis: 3,
      };
      return executionOf({ metrics: metricsOf({ completion, ...changes }) });
    };

    it('keeps the latency until the acceptance apart from the time until the work was finished', () => {
      const { cards } = show(later());

      expect(cards[0]).toBe(
        'Throughput 10.0 req/s finished per second, average of the measured 20 s',
      );
      expect(cards[2]).toBe(
        'Latency, p95 20.0 ms p50 5.0 ms · p99 30.0 ms end to end, until a request was answered or accepted Work finished, p95: 4,250 ms from sending until accepted work was done',
      );
    });

    it('invents no time until the work was finished, and still says where the latency ends', () => {
      const { cards } = show(later(NOTHING));

      expect(cards[0]).toContain('finished per second');
      expect(cards[2]).toContain('end to end, until a request was answered or accepted');
      expect(cards[2]).not.toContain('Work finished');
    });

    it('says that failed work counts as finished', () => {
      const total = operationMetricsOf(200, { SUCCESS: 150, TECHNICAL_ERROR: 50 });
      const { cards } = show(later(undefined, { total }));

      expect(cards[0]).toContain('error responses and failed work count as finished');
      expect(cards[0]).not.toContain('completed');
    });

    it('compares both times of several workloads, and says what each of them is', () => {
      const { element, rows } = show(raceOf(), later(), later(NOTHING));

      expect(rows[0].slice(-4)).toEqual([
        'Latency p50',
        'Latency p95',
        'Latency p99',
        'Work finished p95',
      ]);
      expect(rows.slice(1).map((row) => row.slice(-2))).toEqual([
        ['30.0 ms', 'n/a'],
        ['30.0 ms', '4,250 ms'],
        ['30.0 ms', 'No usable time'],
      ]);
      expect(wordsOf(element.querySelector('.note.later'))).toBe(
        'Latency ends when a request was answered or accepted. Work finished is the time from sending a request until the application had done the accepted work, as its audit reports it.',
      );
    });

    it('has no column for a time that no workload has', () => {
      const unknown = show(raceOf(), later(NOTHING));
      expect(unknown.rows[0].at(-1)).toBe('Latency p99');
      expect(wordsOf(unknown.element.querySelector('.note.later'))).toBe(
        'Latency ends when a request was answered or accepted.',
      );

      const never = show(raceOf(), executionOf());
      expect(never.rows[0].at(-1)).toBe('Latency p99');
      expect(never.element.querySelector('.note')).toBeNull();
    });

    it('leaves no gap in the row of a load that was not finished', () => {
      const { element } = show(later(), executionOf({ metrics: null }));

      expect(element.querySelector('td[colspan]')?.getAttribute('colspan')).toBe('7');
    });
  });

  it('reads right when a single request got no response', () => {
    const { cards } = show(refused(1));

    expect(cards[0]).toContain('not counted: 1 without a response');
    expect(cards[2]).toContain('including 1 without a response');
  });
});

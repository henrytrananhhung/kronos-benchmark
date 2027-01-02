import { ExecutionResult } from '~/shared/models/result.model';
import {
  executionOf,
  metricsOf,
  operationMetricsOf,
  raceOf,
  seriesOf,
} from '~/shared/testing/execution';
import {
  blocksOf,
  endedLabel,
  errorDetails,
  keyFigures,
  latencyRows,
  lateResponses,
  loadRows,
  lowestDelivery,
  matchRows,
  mixInWords,
  mixOf,
  NO_RESPONSE,
  openingAndRest,
  outcomeRows,
  refusalReasons,
  secondsOf,
} from './execution-figures';

const ERRORS = { SUCCESS: 180, CAPACITY_ERROR: 4, TECHNICAL_ERROR: 8, UNKNOWN: 8 };
/** 200 requests whose connection was refused: the worker records each of them as ended, after 0 ms. */
const REFUSED = { samples: 200, min: 0, p50: 0, p95: 0, p99: 0, max: 0, mean: 0 };
const allRefused = () =>
  executionOf({
    metrics: metricsOf({
      total: operationMetricsOf(200, { UNKNOWN: 200 }, { latency: REFUSED }),
      byOperation: { reserve: operationMetricsOf(200, { UNKNOWN: 200 }, { latency: REFUSED }) },
      series: seriesOf(20, () => ({ errors: 10, p50: 0, p95: 0, p99: 0 })),
    }),
  });

describe('the mix of a workload', () => {
  it('has only what was part of it, also an operation that this version does not know', () => {
    expect(mixInWords({ reserve: 100, spaces: 0, deposit: 0 })).toBe('100% reservations');
    expect(mixInWords({ refund: 30, reserve: 70 } as never)).toBe('70% reservations, 30% refund');
  });

  it('is the only one that existed when an older result does not name it', () => {
    const { workload } = executionOf();

    expect(mixOf(workload).recorded).toBe(true);
    expect(mixOf({ ...workload, mix: undefined })).toEqual({
      value: { reserve: 70, spaces: 20, deposit: 10 },
      recorded: false,
    });
    expect(mixOf({ ...workload, type: 'RACE', mix: undefined }).value.reserve).toBe(100);
  });
});

describe('keyFigures', () => {
  it('takes the throughput from the responses while the load ran, and the latency from the worker', () => {
    const series = seriesOf(20, (second) => ({ completed: second < 10 ? 5 : 10 }));
    const figures = keyFigures(executionOf({ metrics: metricsOf({ series }) }));

    expect(figures).toMatchObject({ throughput: 7.5, seconds: 20, p50: 5, p95: 20, p99: 30 });
    expect(figures.atLeast).toBe(false);
    expect(figures.delivery).toEqual({ planned: 200, sent: 200, missing: 0, share: 100 });
    expect(figures.launchSpread).toBeNull();
  });

  it('has no throughput for a race, which is one burst, but the spread of its start', () => {
    const figures = keyFigures(raceOf());

    expect(figures).toMatchObject({ race: true, throughput: null, seconds: null });
    expect(figures.launchSpread).toBe(212.6);
    expect(figures.openingErrors).toBeNull();
  });

  it('counts errors and requests without a response, never an expected refusal', () => {
    const series = seriesOf(20, (second) => ({ errors: second < 10 ? 2 : 0 }));
    const total = operationMetricsOf(200, { ...ERRORS, SUCCESS: 100, REJECTED: 80 });
    const figures = keyFigures(executionOf({ metrics: metricsOf({ total, series }) }));

    expect(figures).toMatchObject({ errors: 20, errorRate: 10, noAnswer: 8, openingErrors: 20 });
    expect(figures.errorResponses).toBe(12);
  });

  it('never counts requests without a response as completed throughput, and shows no latency of them', () => {
    expect(keyFigures(allRefused())).toMatchObject({
      throughput: 0,
      atLeast: false,
      errors: 200,
      errorResponses: 0,
      p50: NO_RESPONSE,
      p95: NO_RESPONSE,
      p99: NO_RESPONSE,
    });
  });

  it('gives the lower limit of the throughput when nobody knows which requests ended without a response', () => {
    // 190 ended while the load ran. Up to 20 of them had no response, and the last 10 ended later.
    const figures = (outcomes: object, ended = 190) => {
      const series = seriesOf(20, (second) => ({ completed: second < 19 ? 10 : ended - 190 }));
      const total = operationMetricsOf(200, outcomes);
      const { throughput, atLeast } = keyFigures(
        executionOf({ metrics: metricsOf({ total, series }) }),
      );
      return { throughput, atLeast };
    };

    expect(figures({ SUCCESS: 180, UNKNOWN: 20 })).toEqual({ throughput: 8.5, atLeast: true });
    // Everything ended in time, so every request with a response counts.
    expect(figures({ SUCCESS: 180, UNKNOWN: 20 }, 200)).toEqual({ throughput: 9, atLeast: false });
    expect(figures({ SUCCESS: 200 })).toEqual({ throughput: 9.5, atLeast: false });
    expect(figures({ SUCCESS: 185, TECHNICAL_ERROR: 15 })).toEqual({
      throughput: 9.5,
      atLeast: false,
    });
  });

  it('keeps an impossible count visible as such', () => {
    const series = seriesOf(20, () => ({ completed: -1 }));
    const total = operationMetricsOf(200, { SUCCESS: 190, UNKNOWN: 10 });

    expect(keyFigures(executionOf({ metrics: metricsOf({ series }) })).throughput).toBe(-1);
    expect(
      keyFigures(executionOf({ metrics: metricsOf({ total, series }) })).throughput,
    ).toBeLessThan(0);
  });

  it('keeps a latency of 0 ms while every request got a response', () => {
    const latency = { ...REFUSED, p95: 1 };
    const total = operationMetricsOf(200, { SUCCESS: 200 }, { latency });

    expect(keyFigures(executionOf({ metrics: metricsOf({ total }) }))).toMatchObject({
      p50: 0,
      p95: 1,
    });
  });

  it('has no numbers for a test that was not finished', () => {
    const figures = keyFigures(executionOf({ metrics: null, correctness: undefined }));

    expect(figures).toMatchObject({
      correctness: null,
      delivery: null,
      throughput: null,
      p95: null,
      errors: null,
      errorRate: null,
    });
  });
});

describe('loadRows', () => {
  const counted = (execution: ExecutionResult) =>
    loadRows(execution).map(({ label, count, share, perSecond }) => [
      label,
      count,
      share,
      perSecond,
    ]);

  it('keeps planned, sent, unanswered, completed and business results apart', () => {
    const outcomes = { SUCCESS: 120, REJECTED: 50, PENDING: 5, TECHNICAL_ERROR: 10, UNKNOWN: 5 };
    const metrics = metricsOf({ submitted: 190, total: operationMetricsOf(190, outcomes) });

    expect(counted(executionOf({ metrics }))).toEqual([
      ['Planned', 200, 100, 10],
      ['Sent', 190, 95, 9.5],
      ['No response', 5, 2.5, 0.25],
      ['Completed', 185, 92.5, 9.25],
      ['Business result', 170, 85, 8.5],
    ]);
  });

  it('calls a refused connection sent, and never completed', () => {
    expect(
      counted(allRefused())
        .slice(1)
        .map(([label, count]) => [label, count]),
    ).toEqual([
      ['Sent', 200],
      ['No response', 200],
      ['Completed', 0],
      ['Business result', 0],
    ]);
    expect(loadRows(allRefused())[1].meaning).toContain('also when the connection failed');
  });

  it('has no rate for a race, and no row without measurements', () => {
    expect(counted(raceOf())[1]).toEqual(['Sent', 1_000, 100, null]);
    expect(loadRows(executionOf({ metrics: null }))).toEqual([]);
  });
});

describe('lateResponses', () => {
  const series = seriesOf(20, (second) => ({ completed: second === 19 ? 3 : 10 }));

  it('counts what came after the end of the load', () => {
    expect(lateResponses(executionOf({ metrics: metricsOf({ series }) }))).toBe(7);
    expect(lateResponses(executionOf())).toBe(0);
  });

  it('names no number when nobody knows which requests ended without a response', () => {
    const total = operationMetricsOf(200, { SUCCESS: 198, UNKNOWN: 2 });

    expect(lateResponses(executionOf({ metrics: metricsOf({ series, total }) }))).toBe(0);
    expect(lateResponses(allRefused())).toBe(0);
  });

  it('says nothing about a race or about work that is finished later', () => {
    const completion = {} as never;

    expect(lateResponses(raceOf({ metrics: metricsOf({ series }) }))).toBe(0);
    expect(lateResponses(executionOf({ metrics: metricsOf({ series, completion }) }))).toBe(0);
    expect(lateResponses(executionOf({ metrics: null }))).toBe(0);
  });
});

describe('outcomeRows', () => {
  const rows = (execution: ExecutionResult) =>
    outcomeRows(execution).map(({ label, planned, sent, excluded }) => [
      label,
      planned,
      sent,
      excluded,
    ]);

  it('separates what was planned and not sent from what was not part of the workload', () => {
    const { workload } = executionOf();
    const mix = { reserve: 0, spaces: 50, deposit: 50 };
    const byOperation = { spaces: operationMetricsOf(40) };

    expect(
      rows(
        executionOf({
          workload: { ...workload, mix },
          planned: { reserve: 0, spaces: 100, deposit: 100 },
          metrics: metricsOf({ byOperation }),
        }),
      ),
    ).toEqual([
      ['Reservations', 0, 0, true],
      ['Reading spaces', 100, 40, false],
      ['Deposits', 100, 0, false],
      ['All', 200, 200, false],
    ]);
  });

  it('shows every operation that the plan or the numbers name, also an unknown one', () => {
    const { workload } = executionOf();
    const execution = executionOf({
      workload: { ...workload, mix: { refund: 30, reserve: 70 } as never },
      planned: { refund: 60, reserve: 140 } as never,
      metrics: metricsOf({
        byOperation: { refund: operationMetricsOf(59), transfer: operationMetricsOf(1) },
      }),
    });

    expect(rows(execution)).toEqual([
      ['Reservations', 140, 0, false],
      ['refund', 60, 59, false],
      ['transfer', null, 1, false],
      ['All', 200, 200, false],
    ]);
  });

  it('knows no plan of each operation in an older result', () => {
    expect(rows(raceOf({ planned: undefined }))[0]).toEqual(['Reservations', null, 1_000, false]);
  });
});

describe('refusalReasons', () => {
  it('names every reason, the most frequent first, and an unknown one as it is', () => {
    const rejectionReasons = {
      OTHER: 2,
      SOMETHING_NEW: 1,
      SPACE_TAKEN: 6,
      BOOKING_CLOSED: 3,
      ALREADY_HAS_SPACE: 5,
      INSUFFICIENT_BALANCE: 4,
    };
    const total = operationMetricsOf(21, { REJECTED: 21 }, { rejectionReasons });

    expect(
      refusalReasons(executionOf({ metrics: metricsOf({ total }) })).map(
        ({ label, count }) => `${label} ${count}`,
      ),
    ).toEqual([
      'space taken 6',
      'already has a space 5',
      'not enough money 4',
      'booking closed 3',
      'other reason 2',
      'SOMETHING_NEW 1',
    ]);
  });
});

describe('errorDetails', () => {
  const details = (errorStatuses?: object, changes: Partial<ExecutionResult> = {}) => {
    const part = operationMetricsOf(200, ERRORS, { errorStatuses });
    return errorDetails(
      executionOf({
        metrics: metricsOf({ total: part, byOperation: { reserve: part } }),
        ...changes,
      }),
    );
  };

  it('counts each status of an operation, the most frequent first, and marks too much load', () => {
    const found = details({
      TECHNICAL_ERROR: { '404': 2, '500': 6 },
      CAPACITY_ERROR: { '503': 4 },
    });

    expect(found?.rows).toEqual([
      {
        label: 'Reservations',
        statuses: [
          { status: '500', count: 6, note: '' },
          { status: '404', count: 2, note: '' },
          { status: '503', count: 4, note: ' (too much load)' },
        ],
      },
    ]);
    expect(found).toMatchObject({ recorded: true, shared: false, later: 0 });
  });

  it('counts accepted work that failed later apart, because it has no status of its own', () => {
    expect(details({ CAPACITY_ERROR: { '503': 4 } })?.later).toBe(8);
  });

  it('knows an older result without the status, and a shared report without it', () => {
    expect(details()).toMatchObject({ recorded: false, shared: false, rows: [] });
    expect(details(undefined, { batchId: undefined })?.shared).toBe(true);
  });

  it('is nothing without an error that came with a response', () => {
    const total = operationMetricsOf(200, { SUCCESS: 190, UNKNOWN: 10 });

    expect(errorDetails(executionOf({ metrics: metricsOf({ total }) }))).toBeNull();
    expect(errorDetails(executionOf({ metrics: null }))).toBeNull();
  });
});

describe('latencyRows', () => {
  it('takes the distribution of all operations from the worker and averages nothing', () => {
    const latency = { samples: 13, min: 1, p50: 7, p95: 11, p99: 14, max: 20, mean: 8.27 };
    const metrics = metricsOf({
      total: operationMetricsOf(13, {}, { latency }),
      byOperation: { reserve: operationMetricsOf(3), deposit: operationMetricsOf(10) },
    });
    const rows = latencyRows(executionOf({ metrics }));

    expect(rows.map(({ label, requests }) => [label, requests])).toEqual([
      ['Reservations', 3],
      ['Deposits', 10],
      ['All', 13],
    ]);
    expect(rows[2]).toMatchObject({ overall: true, mean: 8.27, p50: 7, p95: 11, p99: 14, max: 20 });
  });

  it('leaves out an average that an older result does not have', () => {
    const latency = { samples: 3, min: 1, p50: 2, p95: 3, p99: 4, max: 5 };
    const total = operationMetricsOf(3, {}, { latency });

    expect(latencyRows(executionOf({ metrics: metricsOf({ total }) })).at(-1)?.mean).toBeNull();
  });
});

describe('the latency of requests without a response', () => {
  it('is none for an operation that got no response, whatever the others did', () => {
    const waited = { samples: 4, min: 2_000, p50: 2_000, p95: 2_001, p99: 2_001, max: 2_001 };
    const mixed = { samples: 200, min: 0, p50: 0, p95: 12, p99: 2_001, max: 2_001, mean: 46 };
    const rows = latencyRows(
      executionOf({
        metrics: metricsOf({
          total: operationMetricsOf(200, { SUCCESS: 90, UNKNOWN: 110 }, { latency: mixed }),
          byOperation: {
            deposit: operationMetricsOf(4, { UNKNOWN: 4 }, { latency: waited }),
            spaces: operationMetricsOf(40),
          },
        }),
      }),
    );

    const none = NO_RESPONSE;
    expect(rows).toMatchObject([
      { label: 'Deposits', mean: none, p50: none, p95: none, p99: none, max: none },
      { label: 'Reading spaces', p50: 5, p95: 20 },
      { label: 'All', mean: 46, p50: none, p95: 12, p99: 2_001, max: 2_001 },
    ]);
  });

  it('is none in the seconds and blocks that have nothing else', () => {
    const total = operationMetricsOf(200, { SUCCESS: 190, UNKNOWN: 10 });
    const series = seriesOf(20, (second) =>
      second < 10 ? { p50: 0, p95: 0, p99: 0 } : second === 10 ? { p50: 0, p99: null } : {},
    );
    const seconds = secondsOf(metricsOf({ total, series }));

    expect(seconds[3]).toMatchObject({ p50: NO_RESPONSE, p95: NO_RESPONSE, p99: NO_RESPONSE });
    expect(seconds[10]).toMatchObject({ p50: NO_RESPONSE, p95: 20, p99: null });
    expect(blocksOf(seconds).map(({ highestP99 }) => highestP99)).toEqual([NO_RESPONSE, 30]);
    expect(secondsOf(metricsOf({ series }))).toEqual(series);
    expect(secondsOf(null)).toEqual([]);
  });
});

describe('endedLabel', () => {
  it('says "Completed" only when every request got a response', () => {
    const completion = {} as never;
    const total = operationMetricsOf(200, { SUCCESS: 199, UNKNOWN: 1 });

    expect([
      endedLabel(metricsOf()),
      endedLabel(metricsOf({ completion })),
      endedLabel(metricsOf({ total })),
      endedLabel(metricsOf({ total, completion })),
      endedLabel(null),
    ]).toEqual(['Completed', 'Finished', 'Ended', 'Ended', 'Completed']);
  });
});

describe('the course of the load', () => {
  /** A slow opening, and a gap of five requests in second 14. */
  const series = seriesOf(25, (second) => ({
    submitted: second === 14 ? 5 : second < 10 ? 9 : 10,
    errors: second === 3 ? 2 : 0,
    p95: second < 10 ? 900 : second === 20 ? null : 20,
    outstanding: second === 2 ? 40 : 1,
  }));
  const execution = executionOf({ metrics: metricsOf({ series }) });

  it('is cut into blocks of 10 seconds, the last one shorter', () => {
    expect(
      blocksOf(series).map(({ from, to, planned, sent, delivery }) => [
        from,
        to,
        planned,
        sent,
        delivery,
      ]),
    ).toEqual([
      [0, 10, 100, 90, 90],
      [10, 20, 100, 95, 95],
      [20, 25, 50, 50, 100],
    ]);
  });

  it('keeps the opening apart from the rest, so that a slow start is not spread over the load', () => {
    expect(openingAndRest(execution)).toMatchObject([
      { label: 'Opening', from: 0, to: 10, errors: 2, highestP95: 900, mostOpen: 40 },
      { label: 'Rest of the load', from: 10, to: 25, errors: 0, highestP95: 20, mostOpen: 1 },
    ]);
    expect(openingAndRest(executionOf({ metrics: metricsOf({ series: seriesOf(10) }) }))).toEqual(
      [],
    );
    expect(openingAndRest(raceOf())).toEqual([]);
  });

  it('shows its weakest block and its weakest second', () => {
    expect(lowestDelivery(series)).toMatchObject({
      block: { from: 0, to: 10, delivery: 90 },
      second: { second: 14, delivery: 50 },
    });
    expect(lowestDelivery([])).toBeNull();
    expect(lowestDelivery(seriesOf(3, () => ({ scheduled: 0 })))).toBeNull();
  });

  it('has no highest value where no second has one', () => {
    expect(blocksOf(seriesOf(2, () => ({ p99: null })))[0].highestP99).toBeNull();
  });
});

describe('matchRows', () => {
  it('shows the successful responses beside how they were matched with the audit', () => {
    const matches = { BY_ID: 70, BY_REQUEST: 6, AMBIGUOUS: 3, MISSING: 1 };

    expect(
      matchRows(executionOf({ matching: { reservations: matches, deposits: matches } })),
    ).toMatchObject([
      { label: 'Reservations', successes: 80, byId: 70, concluded: 6, ambiguous: 3, missing: 1 },
      { label: 'Deposits', successes: 20, byId: 70, concluded: 6, ambiguous: 3, missing: 1 },
    ]);
    expect(matchRows(executionOf())).toEqual([]);
  });

  it('tells an operation outside the workload from a number that nobody recorded', () => {
    const nothing = { BY_ID: 0, BY_REQUEST: 0, AMBIGUOUS: 0, MISSING: 0 };
    const matching = { reservations: { ...nothing, BY_ID: 80 }, deposits: nothing };
    const rows = (execution: ExecutionResult) =>
      matchRows(execution).map(({ label, successes, excluded }) => [label, successes, excluded]);
    const race = raceOf({ matching });

    const expected = [
      ['Reservations', 80, false],
      ['Deposits', null, true],
    ];
    expect(rows(race)).toEqual(expected);
    // An older result names no mix, and a race had only reservations then.
    expect(rows({ ...race, workload: { ...race.workload, mix: undefined } })).toEqual(expected);
    expect(rows(executionOf({ matching, metrics: null }))).toEqual([
      ['Reservations', null, false],
      ['Deposits', null, false],
    ]);
  });
});

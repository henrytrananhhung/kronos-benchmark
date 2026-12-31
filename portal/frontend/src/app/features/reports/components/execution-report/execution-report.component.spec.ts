import { TestBed } from '@angular/core/testing';
import { Component, input } from '@angular/core';
import { ExecutionResult } from '~/shared/models/result.model';
import { TimeChartComponent } from '../time-chart/time-chart.component';
import { ExecutionReportComponent } from './execution-report.component';

@Component({ selector: 'kronos-time-chart', template: '{{ title() }}' })
class ChartStubComponent {
  readonly title = input<string>();
  readonly unit = input<string>();
  readonly lines = input<unknown[]>();
}

const LATENCY = { samples: 3, min: 1, p50: 2, p95: 3.25, p99: 4, max: 5 };
const OUTCOMES = {
  SUCCESS: 80,
  REJECTED: 920,
  PENDING: 0,
  CAPACITY_ERROR: 1,
  TECHNICAL_ERROR: 2,
  UNKNOWN: 3,
};
const RESERVE = {
  submitted: 1006,
  outcomes: OUTCOMES,
  rejectionReasons: { SPACE_TAKEN: 920 },
  latency: LATENCY,
};
const RESULT: ExecutionResult = {
  workload: {
    id: 'race',
    type: 'RACE',
    users: 1000,
    spaces: 80,
    warmUpSeconds: 20,
    preAllocatedVUs: 1000,
    maxVUs: 1000,
  },
  batchId: 'b1',
  verdict: 'FAIL',
  metrics: {
    scheduled: 1010,
    submitted: 1006,
    dropped: 4,
    httpRequests: 2000,
    launchSpreadMillis: 35,
    total: RESERVE,
    byOperation: { reserve: RESERVE },
    series: [
      {
        second: 0,
        scheduled: 1010,
        submitted: 1006,
        completed: 1006,
        outstanding: 0,
        errors: 6,
        p50: 2,
        p95: 3,
        p99: 4,
      },
    ],
  },
  matching: null,
  checks: [
    {
      id: 'reservation.unique-space',
      group: 'RESERVATION',
      status: 'FAIL',
      description: 'No space is given to two users',
      expected: 'At most one user per space',
      actual: '81 reservations',
      evidence: 'BOTH',
      offenders: ['space 7'],
      offenderCount: 25,
      hint: 'Use a unique constraint',
    },
  ],
  preparation: null,
  generator: null,
  cleanup: { confirmed: false, detail: 'The application did not answer' },
  notes: [],
};

describe('ExecutionReportComponent', () => {
  function show(
    execution: ExecutionResult,
    tolerance: number | null = null,
    official = false,
  ): HTMLElement {
    TestBed.overrideComponent(ExecutionReportComponent, {
      remove: { imports: [TimeChartComponent] },
      add: { imports: [ChartStubComponent] },
    });
    const fixture = TestBed.createComponent(ExecutionReportComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.componentRef.setInput('tolerance', tolerance);
    fixture.componentRef.setInput('official', official);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows delivery, refusals, errors and the proof of a violation', () => {
    const text = show(RESULT).textContent.replace(/\s+/g, ' ');

    expect(text).toContain('requests that Kronos sent; 4 dropped by Kronos');
    expect(text).toContain('space taken 920');
    expect(text).toMatch(/Technical errors\s*6/);
    expect(text).toContain('25 affected:');
    expect(text).toContain('space 7');
    expect(text).toContain('Only the first 1 are in the result');
    expect(text).toContain('Use a unique constraint');
    expect(text).toContain('Not confirmed');
  });

  it('names every refusal reason and operation, and shows an unknown one as it is', () => {
    const total = {
      ...RESERVE,
      rejectionReasons: {
        SPACE_TAKEN: 6,
        ALREADY_HAS_SPACE: 5,
        INSUFFICIENT_BALANCE: 4,
        BOOKING_CLOSED: 3,
        OTHER: 2,
        SOMETHING_NEW: 1,
      },
    };
    const byOperation = { reserve: RESERVE, spaces: RESERVE, deposit: RESERVE, refund: RESERVE };
    const element = show({ ...RESULT, metrics: { ...RESULT.metrics!, total, byOperation } });

    expect(element.textContent.replace(/\s+/g, ' ')).toContain(
      'Refused because: space taken 6, already has a space 5, not enough money 4, booking closed 3, other reason 2, SOMETHING_NEW 1',
    );
    const names = [...element.querySelectorAll('tbody th')].map((cell) => cell.textContent.trim());
    expect(names.join('|')).toContain('Reservations|Reading spaces|Deposits|refund|All');
  });

  describe('the HTTP status of errors', () => {
    function statuses(errorStatuses: unknown, changes: object = {}): string {
      const part = { ...RESERVE, errorStatuses };
      const metrics = { ...RESULT.metrics!, total: part, byOperation: { reserve: part } };
      const element = show({ ...RESULT, metrics, ...changes } as unknown as ExecutionResult);
      return (element.querySelector('.error-statuses')?.textContent ?? '').replace(/\s+/g, ' ');
    }

    it('is counted for each operation, the most frequent first, apart from too much load', () => {
      const text = statuses({
        TECHNICAL_ERROR: { '404': 1, '500': 1 },
        CAPACITY_ERROR: { '503': 1 },
      });

      expect(text).toContain('Reservations: HTTP 404: 1, HTTP 500: 1, HTTP 503 (too much load): 1');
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

      expect(text).toContain('Only people with a role on the application see it');
      expect(text).not.toContain('Not recorded');
    });

    it('shows a count below zero as an invalid measurement', () => {
      const text = statuses({ TECHNICAL_ERROR: { '404': -2 } });

      expect(text).toContain('HTTP 404: Invalid measurement');
      expect(text).not.toMatch(/[-−]\d/);
    });

    it('is left out of a run without errors', () => {
      const outcomes = { ...OUTCOMES, CAPACITY_ERROR: 0, TECHNICAL_ERROR: 0 };
      const part = { ...RESERVE, outcomes };
      const metrics = { ...RESULT.metrics!, total: part, byOperation: { reserve: part } };

      expect(show({ ...RESULT, metrics }).querySelector('.error-statuses')).toBeNull();
    });
  });

  it('shows charts only for a load over time', () => {
    expect(show(RESULT).querySelector('kronos-time-chart')).toBeNull();
    TestBed.resetTestingModule();
    const workload = { ...RESULT.workload, type: 'SUSTAINED' as const, ratePerSecond: 20 };
    expect(show({ ...RESULT, workload }).querySelectorAll('kronos-time-chart')).toHaveLength(3);
  });

  it('labels the mix of an older result as not recorded, and shows planned against sent', () => {
    const element = show(RESULT);
    const text = element.textContent.replace(/\s+/g, ' ');

    expect(text).toContain('100% reservations, 0% space reads, 0% deposits');
    expect(element.querySelector('.historical-mix')!.textContent).toContain('not recorded');
    const rows = [...element.querySelectorAll('.delivery tbody tr')].map((row) =>
      [...row.children].map((cell) => cell.textContent.trim()).join(' '),
    );
    expect(rows).toEqual([
      'Reservations not recorded 1,006',
      'Reading spaces Not part of this workload',
      'Deposits Not part of this workload',
    ]);
  });

  it('separates operations that were planned but not sent from operations outside the workload', () => {
    const workload = {
      ...RESULT.workload,
      id: 'sustained-1',
      type: 'SUSTAINED' as const,
      ratePerSecond: 10,
      durationSeconds: 10,
      mix: { reserve: 0, spaces: 50, deposit: 50 },
    };
    const spaces = { ...RESERVE, submitted: 40 };
    const element = show({
      ...RESULT,
      workload,
      planned: { reserve: 0, spaces: 50, deposit: 50 },
      metrics: { ...RESULT.metrics!, byOperation: { spaces } },
    });

    expect(element.querySelector('.historical-mix')).toBeNull();
    const rows = [...element.querySelectorAll('.delivery tbody tr')].map((row) =>
      [...row.children].map((cell) => cell.textContent.trim()).join(' '),
    );
    expect(rows).toEqual([
      'Reservations Not part of this workload',
      'Reading spaces 50 40',
      'Deposits 50 0',
    ]);
  });

  it('never counts a check that does not apply as passed', () => {
    const check = RESULT.checks[0];
    const element = show({
      ...RESULT,
      checks: [
        { ...check, id: 'a', status: 'PASS' },
        { ...check, id: 'b', status: 'NOT_APPLICABLE' },
        { ...check, id: 'c', status: 'NOT_APPLICABLE' },
      ],
    });
    const counts = element.querySelector('.check-counts')!.textContent.replace(/\s+/g, ' ');

    expect(counts).toContain('1 passed');
    expect(counts).toContain('2 not applicable.');
    expect(counts).toContain('Not applicable: not part of this workload, so not tested');
    expect(element.textContent).toContain('Not applicable');
  });

  it('shows when accepted work was finished, apart from the answer times', () => {
    const part = {
      accepted: 7200,
      completed: 7199,
      outstanding: 1,
      withoutTime: 2,
      latency: { samples: 7197, min: 2000, p50: 2110, p95: 2250, p99: 2300, max: 2400 },
    };
    const nothing = { samples: 0, min: null, p50: null, p95: null, p99: null, max: null };
    const completion = {
      total: part,
      byOperation: {
        reserve: part,
        deposit: { ...part, accepted: 1, completed: 0, outstanding: 1, latency: nothing },
      },
      openAtLoadEnd: 95,
      backlogGrowthPerSecond: 8.04,
      settled: true,
      settlementMillis: 4200,
      clockUncertaintyMillis: 3,
    };
    const element = show({ ...RESULT, metrics: { ...RESULT.metrics!, completion } });
    const later = element.querySelector('.finished-later')!;
    const rows = [...later.querySelectorAll('tbody tr')].map((row) =>
      [...row.children].map((cell) => cell.textContent.trim()).join(' '),
    );

    expect(rows[0]).toBe('Reservations 7,200 7,199 1 2 Not recorded 2,110 2,250 2,300 2,400');
    expect(rows[1]).toBe('Deposits 1 0 1 2 – – – – –');
    expect(rows[2]).toContain('All 7,200');
    const text = later.textContent.replace(/\s+/g, ' ');
    expect(text).toContain('Open when the load ended: 95.');
    expect(text).toContain('Open work grew by 8.0 operations per second from minute 2 to minute 3');
    expect(text).toContain('nothing is open 4.2 s after the load');
    expect(element.textContent).toContain('Not finished');
    const overall = element.querySelector('table.latency tr.overall')!.textContent;
    expect(overall.replace(/\s+/g, ' ')).toContain('3.3');
  });

  /** The text of each row of the table of answer times. */
  function latencyRows(element: HTMLElement): string[] {
    return [...element.querySelectorAll('table.latency tbody tr')].map((row) =>
      [...row.children].map((cell) => cell.textContent.trim()).join(' '),
    );
  }

  it('shows the answer times of each operation and of all together, as the worker calculated them', () => {
    const reserve = { ...RESERVE, latency: { ...LATENCY, mean: 2.5 } };
    const deposit = {
      ...RESERVE,
      submitted: 10,
      latency: { samples: 10, min: 1, p50: 9, p95: 12, p99: 15, max: 20, mean: 10 },
    };
    // The overall distribution comes from all single answers; the page must not average the rows.
    const total = {
      ...RESERVE,
      latency: { samples: 13, min: 1, p50: 7, p95: 11, p99: 14, max: 20, mean: 8.27 },
    };
    const element = show({
      ...RESULT,
      metrics: { ...RESULT.metrics!, total, byOperation: { reserve, deposit } },
    });

    expect(latencyRows(element)).toEqual([
      'Reservations 3 2.5 2 3.3 4 5',
      'Deposits 10 10 9 12 15 20',
      'All business operations 13 8.3 7 11 14 20',
    ]);
  });

  it('says "Not recorded" for an average that an older result does not have', () => {
    expect(latencyRows(show(RESULT))).toEqual([
      'Reservations 3 Not recorded 2 3.3 4 5',
      'All business operations 3 Not recorded 2 3.3 4 5',
    ]);
  });

  it('separates correctness, measurements and evidence, and names what needs a separate look', () => {
    const served = {
      id: 'performance.served',
      group: 'PERFORMANCE' as const,
      status: 'REPORTED' as const,
      description: 'Every user of the race got an answer',
      expected: 'A success or a business refusal for every user',
      actual: '994 of 1000 users got a space or a business refusal',
      evidence: 'BOTH' as const,
      offenders: [],
      offenderCount: 0,
      hint: null,
    };
    const unique = { ...RESULT.checks[0], status: 'PASS' as const };
    const element = show({
      ...RESULT,
      verdict: 'PASS',
      correctness: 'PASS',
      checks: [unique, served],
    });
    const text = element.textContent.replace(/\s+/g, ' ');

    const sections = [...element.querySelectorAll('h3')].map((heading) =>
      heading.textContent.trim(),
    );
    expect(sections.slice(0, 5)).toEqual([
      'Functional correctness',
      'Non-functional evaluation',
      'Evidence and execution integrity',
      'Google Cloud infrastructure',
      'Kronos load generator',
    ]);
    expect(text).toContain('these numbers do not decide the result');
    expect(text).toMatch(/Technical errors\s*6/);
    expect(text).toContain('0.596% of sent');
    expect(text).toContain('a value that was not collected is shown as missing, never as zero');
    // What needs a look in the numbers is said once, and never repeated as a second verdict.
    const attention = element.querySelectorAll('kronos-message.attention');
    expect(attention).toHaveLength(1);
    expect(attention[0].querySelector('.heading')!.textContent).toBe('Needs attention');
    expect(attention[0].textContent).toContain('3 requests got no answer');
    expect(attention[0].textContent).toContain('Kronos dropped 4 planned operations');
    expect(text).toContain('994 of 1000 users');
    expect(text).not.toContain('What went wrong');
    const details = element.querySelector<HTMLDetailsElement>('#details-race')!;
    expect(details.open).toBe(false);
    expect(details.textContent).toContain('All checks with their evidence');
  });

  it('says so when accepted work was never reported as finished, and shows no invented time', () => {
    const latency = { samples: 0, min: null, p50: null, p95: null, p99: null, max: null };
    const part = { accepted: 5, completed: 0, outstanding: 5, withoutTime: 0, latency };
    const completion = {
      total: part,
      byOperation: { reserve: part },
      openAtLoadEnd: null,
      backlogGrowthPerSecond: null,
      settled: false,
      settlementMillis: null,
      clockUncertaintyMillis: null,
    };
    const later = show({
      ...RESULT,
      metrics: { ...RESULT.metrics!, completion },
    }).querySelector('.finished-later')!;

    expect(later.querySelector('tbody tr')!.textContent).toContain('–');
    expect(later.textContent).toContain('never reported that nothing is open');
    expect(later.textContent).not.toContain('0 ms');
  });

  it('adds nothing to a result without accepted work', () => {
    const element = show(RESULT);

    expect(element.querySelector('.finished-later')).toBeNull();
    expect(element.textContent).not.toContain('Not finished');
  });

  it('does not invent numbers for a test that was not finished', () => {
    const element = show({ ...RESULT, metrics: null, checks: [], cleanup: null });

    expect(element.textContent).toContain('there are no measurements');
    expect(element.textContent).toContain('Not reached');
    expect(element.querySelector('.tiles')).toBeNull();
  });

  it('reports every operation of the result, also one that this version does not know', () => {
    const element = show({
      ...RESULT,
      workload: {
        ...RESULT.workload,
        type: 'SUSTAINED',
        mix: { refund: 30, reserve: 70 } as unknown as ExecutionResult['workload']['mix'],
      },
      planned: { refund: 30, reserve: 70 } as unknown as ExecutionResult['planned'],
      metrics: { ...RESULT.metrics!, byOperation: { refund: { ...RESERVE, submitted: 29 } } },
    });

    expect(element.textContent).toContain('70% reservations, 30% refund');
    const rows = [...element.querySelectorAll<HTMLTableElement>('table.delivery tbody tr')];
    expect(
      rows.map((row) => [...row.querySelectorAll('th, td')].map((cell) => cell.textContent.trim())),
    ).toEqual([
      ['Reservations', '70', '0'],
      ['refund', '30', '29'],
    ]);
  });

  it('shows a known shortfall over time, without a claim of the whole target or a change of the verdict', () => {
    const series = Array.from({ length: 30 }, (_, second) => {
      const submitted = second === 14 ? 5 : second >= 10 && second < 20 ? 9 : 10;
      return {
        second,
        scheduled: 10,
        submitted,
        completed: submitted,
        outstanding: 0,
        errors: 0,
        p50: 2,
        p95: second < 10 ? 900 : 3,
        p99: 4,
      };
    });
    const delivered = {
      ...RESULT.checks[0],
      id: 'performance.load-delivered',
      group: 'PERFORMANCE' as const,
      status: 'REPORTED' as const,
      description: 'Kronos sent the agreed load',
      actual:
        '286 of 300 sent. Target not reached: 95.333% delivered, 14 planned operations not sent (4.667%, above the proposed reference of 1%, which is not approved). k6 dropped these iterations, a limit of the load generator. Reported, not judged: it does not change the verdict',
      offenders: ['seconds 10 to 20: 86 of 100 sent'],
      offenderCount: 1,
      hint: null,
    };
    const element = show(
      {
        ...RESULT,
        verdict: 'PASS',
        correctness: 'PASS',
        workload: { ...RESULT.workload, id: 'sustained-1', type: 'SUSTAINED', ratePerSecond: 10 },
        metrics: { ...RESULT.metrics!, scheduled: 300, submitted: 286, dropped: 14, series },
        checks: [{ ...RESULT.checks[0], status: 'PASS' }, delivered],
      },
      1,
    );
    const text = element.textContent.replace(/\s+/g, ' ');

    expect(text).toContain('whole load 95.33%');
    expect(text).toContain('lowest block of 10 seconds 86.00% (seconds 10 to 20)');
    expect(text).toContain('lowest single second 50.00% (second 14)');
    expect(element.querySelector('.windows')!.hasAttribute('data-alert')).toBe(true);
    expect(element.querySelector('header .shortfall-tag')!.textContent).toContain(
      'Workload target not reached',
    );
    const attention = element.querySelector('kronos-message.attention')!.textContent;
    expect(attention).toContain('Workload target not reached: 286 of 300 sent');
    expect(attention).toContain('it does not change the verdict');
    expect(text).toContain(
      'The proposed tolerance of 1% is a reference for review, not an approved limit',
    );
    // The slow opening is shown on its own, not spread over the load.
    const opening = [...element.querySelectorAll('tr')].find((row) =>
      row.textContent.includes('Opening'),
    )!;
    expect(opening.textContent).toContain('900');
    expect(text).not.toContain('Needs review');
  });

  /** Each requirement as "title status counts". */
  function requirements(element: HTMLElement): string[] {
    return [...element.querySelectorAll('.requirement > summary')].map((summary) =>
      [...summary.children].map((part) => part.textContent.replace(/\s+/g, ' ').trim()).join(' | '),
    );
  }

  it('groups the checks by requirement, opens what failed, and says what no check covers', () => {
    const check = RESULT.checks[0];
    const passed = { ...check, status: 'PASS' as const, offenders: [], offenderCount: 0 };
    const element = show({
      ...RESULT,
      checks: [
        check,
        { ...passed, id: 'reservation.board' },
        { ...passed, id: 'financial.deposits', group: 'FINANCIAL', status: 'NOT_APPLICABLE' },
        { ...passed, id: 'reconciliation.records', group: 'RECONCILIATION', status: 'INCOMPLETE' },
        { ...passed, id: 'reconciliation.something-new', group: 'RECONCILIATION' },
      ],
    });

    const rows = requirements(element);
    expect(rows[0]).toBe('No duplicate parking reservations | ✕Fail | 1 failed');
    expect(rows).toContain(
      'Parking availability on the board | ✓Pass | 1 passed | Not checked: whether the board shows the end of the licence plate.',
    );
    expect(rows).toContain(
      'Complete records of requests and stored data | ?Incomplete | 1 incomplete',
    );
    expect(rows).toContain('Other checks | ✓Pass | 1 passed');
    expect(element.querySelector('.not-tested')!.textContent).toMatch(/not tested:\s*Deposits/);
    const opened = [...element.querySelectorAll<HTMLDetailsElement>('.requirement')]
      .filter(({ open }) => open)
      .map(({ id }) => id);
    expect(opened).toEqual(['functional-double-booking-race', 'evidence-records-race']);
    // Every check stays readable in its row and in the list of all checks.
    expect(element.querySelectorAll('.requirement kronos-checks-table tbody tr')).toHaveLength(4);
    expect(element.querySelectorAll('#details-race kronos-checks-table')).toHaveLength(1);
  });

  it('counts scheduled, delivered, completed and business operations apart', () => {
    const outcomes = { ...OUTCOMES, SUCCESS: 700, REJECTED: 200, PENDING: 50, TECHNICAL_ERROR: 20 };
    const total = {
      ...RESERVE,
      submitted: 980,
      outcomes: { ...outcomes, CAPACITY_ERROR: 0, UNKNOWN: 10 },
    };
    const series = Array.from({ length: 10 }, (_, second) => ({
      ...RESULT.metrics!.series[0],
      second,
      scheduled: 100,
      submitted: 98,
      completed: 90,
    }));
    const element = show({
      ...RESULT,
      workload: { ...RESULT.workload, type: 'SUSTAINED', ratePerSecond: 100, durationSeconds: 10 },
      metrics: { ...RESULT.metrics!, scheduled: 1000, submitted: 980, dropped: 20, total, series },
    });
    const rows = [...element.querySelectorAll('table.load tbody tr')].map((row) =>
      [...row.children]
        .slice(0, 4)
        .map((cell) => cell.textContent.trim())
        .join(' '),
    );

    expect(rows).toEqual([
      'Scheduled 1,000 100.00% 100',
      'Delivered 980 98.00% 98',
      'Completed 970 97.00% 97',
      'Business result 900 90.00% 90',
    ]);
    expect(element.querySelector('.tiles')!.textContent.replace(/\s+/g, ' ')).toContain(
      'HTTP throughput 90 /s',
    );
  });

  it('names a load as required only for an official benchmark', () => {
    expect(show(RESULT).textContent).not.toContain('Required by the project');
    TestBed.resetTestingModule();
    expect(show(RESULT, null, true).textContent.replace(/\s+/g, ' ')).toContain(
      'Required by the project: 1,000 users at the same time for 80 spaces.',
    );
  });

  it('shows no number below zero anywhere, and hides no failure for it', () => {
    const latency = { samples: -1, min: -1, p50: -2, p95: -3, p99: -4, max: -5, mean: -2 };
    const outcomes = Object.fromEntries(Object.keys(OUTCOMES).map((name) => [name, -3]));
    const part = { submitted: -7, outcomes, rejectionReasons: { SPACE_TAKEN: -2 }, latency };
    const later = { accepted: -1, completed: -2, outstanding: -3, withoutTime: -4, latency };
    const series = Array.from({ length: 12 }, (_, second) => ({
      second,
      scheduled: -1,
      submitted: -2,
      completed: -3,
      outstanding: -4,
      errors: -5,
      p50: -6,
      p95: -7,
      p99: -8,
    }));
    const matches = { BY_ID: -1, BY_REQUEST: -2, AMBIGUOUS: -3, MISSING: -4 };
    const negative = {
      ...RESULT,
      workload: { ...RESULT.workload, type: 'SUSTAINED', ratePerSecond: 10, durationSeconds: 12 },
      planned: { reserve: -5, spaces: -6, deposit: -7 },
      metrics: {
        scheduled: -10,
        submitted: -20,
        dropped: -30,
        httpRequests: -40,
        launchSpreadMillis: -50,
        total: part,
        byOperation: { reserve: part, deposit: part },
        series,
        completion: {
          total: later,
          byOperation: { reserve: later, deposit: later },
          openAtLoadEnd: -1,
          backlogGrowthPerSecond: -3.2,
          settled: true,
          settlementMillis: -100,
          clockUncertaintyMillis: -5,
        },
      },
      matching: { reservations: matches, deposits: matches },
      preparation: { operations: -1, planBytes: -2, durationMillis: -3 },
      cleanup: { confirmed: false, detail: 'left -3 records' },
      notes: ['Difference: -4 ms'],
      checks: [
        {
          ...RESULT.checks[0],
          id: 'financial.balance',
          group: 'FINANCIAL',
          expected: 'no less than -1',
          actual: 'lowest balance -1000',
          offenders: ['user u1: closing -1000, below zero'],
          offenderCount: 1,
          hint: 'Look at -1000',
        },
        {
          ...RESULT.checks[0],
          id: 'performance.keeps-pace',
          group: 'PERFORMANCE',
          status: 'PASS',
          actual: 'Open operations grow by -3.2 per second, at most 15.0 are allowed',
        },
      ],
    } as unknown as ExecutionResult;
    const element = show(negative, 1, true);

    expect(element.textContent).not.toMatch(/[-−]\d/);
    const labels = [...element.querySelectorAll('[aria-label], [title]')].map(
      (part) => `${part.getAttribute('aria-label')} ${part.getAttribute('title')}`,
    );
    expect(labels.join()).not.toMatch(/[-−]\d/);
    const text = element.textContent.replace(/\s+/g, ' ');
    expect(text).toContain('Invalid measurement');
    expect(text).toContain('user u1: closing 1000 below zero');
    expect(text).toContain('Open work shrank by 3.2 operations per second');
    expect(text).toContain('Open operations shrink by 3.2 per second');
    expect(requirements(element)).toContainEqual(
      expect.stringMatching(/^Payments and balances \| ✕Fail \| 1 failed/),
    );
  });
});

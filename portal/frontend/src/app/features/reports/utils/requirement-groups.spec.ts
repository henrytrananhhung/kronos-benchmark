import { Check, ExecutionResult } from '~/shared/models/result.model';
import { checkOf } from '~/shared/testing/execution';
import {
  findingsOf,
  isVerified,
  ReportSection,
  requirementRows,
  unverifiedRequirements,
} from './requirement-groups';

/** Every check that the worker can write today, by its verifier. */
const KNOWN: Record<string, string[]> = {
  reservation: [
    'unique-space',
    'unique-user',
    'confirmed-stored',
    'explained',
    'details',
    'true-rejections',
    'expected-rejections',
    'race-total',
    'board',
    'isolated',
    'first-come-first-served',
  ],
  financial: ['price', 'one-charge', 'opening', 'balance', 'charged-total', 'deposits'],
  reconciliation: [
    'records',
    'settled',
    'audit-complete',
    'pending',
    'operations-match',
    'excluded-untouched',
  ],
  performance: ['load-delivered', 'served', 'keeps-pace'],
};
const SECTIONS: ReportSection[] = ['FUNCTIONAL', 'LOAD', 'EVIDENCE'];

const check = (id: string, status: Check['status'] = 'PASS', changes: Partial<Check> = {}) =>
  checkOf(id, { status, ...changes });
const ALL = Object.entries(KNOWN).flatMap(([group, names]) =>
  names.map((name) => check(`${group}.${name}`)),
);

function rowsOf(checks: Check[]) {
  return SECTIONS.flatMap((section) => requirementRows(checks, section).rows);
}

function execution(id: string, checks: Check[]): ExecutionResult {
  return { workload: { id }, checks } as unknown as ExecutionResult;
}

describe('requirementRows', () => {
  it('puts every check of the worker in exactly one row, none of them in "Other checks"', () => {
    const rows = rowsOf(ALL);

    expect(rows.flatMap(({ checks }) => checks.map(({ id }) => id)).sort()).toEqual(
      ALL.map(({ id }) => id).sort(),
    );
    expect(rows.map(({ title }) => title)).not.toContain('Other checks');
  });

  it('shows a check that it does not know in the section of its group', () => {
    const [functional, load, evidence] = SECTIONS.map((section) =>
      requirementRows(
        [
          check('financial.refund', 'FAIL'),
          check('performance.warm'),
          check('cleanup.confirmed', 'INCOMPLETE'),
        ],
        section,
      ).rows.find(({ title }) => title === 'Other checks')!,
    );

    expect(functional.checks.map(({ id }) => id)).toEqual(['financial.refund']);
    expect(functional.status).toBe('FAIL');
    expect(load.checks.map(({ id }) => id)).toEqual(['performance.warm']);
    expect(evidence.checks.map(({ id }) => id)).toEqual(['cleanup.confirmed']);
  });

  it.each([
    [['PASS', 'FAIL', 'INCOMPLETE'], 'FAIL', '1 failed · 1 incomplete · 1 passed', true],
    [
      ['PASS', 'INVALID', 'INCOMPLETE'],
      'INCOMPLETE',
      '1 incomplete · 1 to review · 1 passed',
      true,
    ],
    [
      ['PASS', 'INVALID', 'REPORTED'],
      'INVALID',
      '1 to review · 1 reported, not judged · 1 passed',
      true,
    ],
    [['PASS', 'PASS', 'NOT_VERIFIED'], 'NOT_VERIFIED', '1 not verified · 2 passed', false],
    [['PASS', 'NOT_APPLICABLE', 'PASS'], 'PASS', '2 passed · 1 not applicable', false],
  ] as const)('never looks better than one of its checks: %s', (statuses, status, counts, open) => {
    const checks = ['price', 'opening', 'balance'].map((name, index) =>
      check(`financial.${name}`, statuses[index]),
    );
    const row = requirementRows(checks, 'FUNCTIONAL').rows.find(({ id }) => id === 'payments')!;

    expect(row.status).toBe(status);
    expect(row.counts).toBe(counts);
    expect(row.open).toBe(open);
    expect(row.checks[0].status).toBe(status);
  });

  it('names what lies outside the workload as not tested, never as a row that passed', () => {
    const { rows, notTested } = requirementRows(
      [check('financial.deposits', 'NOT_APPLICABLE')],
      'FUNCTIONAL',
    );

    expect(notTested).toEqual(['Deposits']);
    expect(rows.map(({ id }) => id)).not.toContain('deposits');
  });

  it('has no row for a requirement that nothing judged, and says it of the load and the evidence', () => {
    const checks = [
      check('reservation.unique-space'),
      check('reservation.first-come-first-served', 'NOT_VERIFIED'),
    ];

    expect(requirementRows(checks, 'FUNCTIONAL').rows.map(({ id }) => id)).toEqual([
      'double-booking',
    ]);
    const [load] = requirementRows(checks, 'LOAD').rows;
    expect([load.status, load.counts]).toEqual(['NOT_VERIFIED', 'this result has no check for it']);
  });

  it('says beside a pass what the checks do not cover', () => {
    const rows = rowsOf(ALL);
    const gap = (id: string) => rows.find((row) => row.id === id)!.gap;

    expect(gap('reservations')).toBe('refusal without enough money');
    expect(gap('payments')).toBe('moment of the charge');
    expect(gap('availability')).toBe('licence plate on the board');
    expect(gap('double-booking')).toBeNull();
  });
});

describe('unverifiedRequirements', () => {
  const everything = ALL.map((one) =>
    one.id === 'reservation.first-come-first-served'
      ? { ...one, status: 'NOT_VERIFIED' as const }
      : one,
  );
  const titles = (...executions: ExecutionResult[]) =>
    unverifiedRequirements(executions).map(({ title }) => title);

  it('names what no check covers and what no benchmark looks at, once for all workloads', () => {
    expect(titles(execution('race', everything), execution('sustained-1', everything))).toEqual([
      'Correct reservations and refusals',
      'Payments and balances',
      'Parking availability on the board',
      'First come, first served',
      'Opening at 8 PM',
      'Security',
      'User interface',
    ]);
  });

  it('adds a requirement without any check, and names the workloads where only some lack it', () => {
    const without = (id: string) => everything.filter((one) => one.id !== id);
    const missing = execution('sustained-1', without('reservation.unique-user'));
    const open = { what: 'The whole requirement', why: 'This result has no check for it' };

    expect(unverifiedRequirements([missing])).toContainEqual({
      title: 'One reservation per user and vehicle',
      ...open,
    });
    expect(unverifiedRequirements([execution('race', everything), missing])).toContainEqual({
      title: 'One reservation per user and vehicle (sustained-1)',
      ...open,
    });
  });

  it('gives the words of a check that could not verify its rule', () => {
    const checks = everything.map((one) =>
      one.id === 'financial.deposits'
        ? check(one.id, 'NOT_VERIFIED', { actual: 'The audit has no deposits' })
        : one,
    );

    expect(unverifiedRequirements([execution('race', checks)])).toContainEqual({
      title: 'Deposits',
      what: 'Rule financial.deposits',
      why: 'The audit has no deposits',
    });
  });

  it('counts nothing as open that lies outside the workload', () => {
    const checks = everything.map((one) =>
      one.id === 'financial.deposits' ? check(one.id, 'NOT_APPLICABLE') : one,
    );

    expect(titles(execution('race', checks))).not.toContain('Deposits');
  });

  it('still names the general gaps when the run ended before its verification', () => {
    const ended = execution('race', [check('cleanup.confirmed', 'INCOMPLETE')]);

    expect(isVerified(ended)).toBe(false);
    expect(isVerified(execution('race', everything))).toBe(true);
    expect(titles(ended)).toEqual([
      'Correct reservations and refusals',
      'Payments and balances',
      'Parking availability on the board',
      'First come, first served',
      'Opening at 8 PM',
      'Security',
      'User interface',
    ]);
  });
});

describe('findingsOf', () => {
  it('lists what failed first, from every execution and section, with the row that holds it', () => {
    const findings = findingsOf([
      execution('race', [check('performance.load-delivered', 'INVALID'), check('financial.price')]),
      execution('sustained-1', [
        check('reservation.unique-space', 'FAIL', { offenderCount: 3, offenders: ['at -1', 'b'] }),
        check('performance.served', 'REPORTED'),
      ]),
    ]);

    expect(findings).toEqual([
      {
        status: 'FAIL',
        workload: 'sustained-1',
        found: 'found reservation.unique-space',
        affected: 3,
        example: 'at 1 below zero',
        checks: [
          {
            id: 'reservation.unique-space',
            description: 'Rule reservation.unique-space',
            row: 'functional-double-booking-sustained-1',
          },
        ],
      },
      {
        status: 'INVALID',
        workload: 'race',
        found: 'found performance.load-delivered',
        affected: 0,
        example: null,
        checks: [
          {
            id: 'performance.load-delivered',
            description: 'Rule performance.load-delivered',
            row: 'load-load-race',
          },
        ],
      },
    ]);
  });

  it('writes the counts like the rest of the report, but never changes an ID', () => {
    const findings = findingsOf([
      execution('race', [
        check('reservation.unique-space', 'FAIL', {
          actual: '1080 reservations for 80 spaces',
          offenders: ['space 7: users 1009, 1061'],
          offenderCount: 1,
        }),
      ]),
    ]);

    expect(findings.map(({ found, example }) => [found, example])).toEqual([
      ['1,080 reservations for 80 spaces', 'space 7: users 1009, 1061'],
    ]);
  });

  it('says a reason once that stopped several checks, but keeps every failure on its own', () => {
    const actual = 'The audit could not be read';
    const findings = findingsOf([
      execution('race', [
        check('financial.price', 'INCOMPLETE', { actual }),
        check('financial.balance', 'INCOMPLETE', { actual }),
        check('reservation.board', 'FAIL', { actual: 'wrong' }),
        check('reservation.details', 'FAIL', { actual: 'wrong' }),
      ]),
      execution('sustained-1', [check('financial.price', 'INCOMPLETE', { actual })]),
    ]);

    expect(findings.map(({ workload, checks }) => [workload, checks.length])).toEqual([
      ['race', 1],
      ['race', 1],
      ['race', 2],
      ['sustained-1', 1],
    ]);
  });
});

import { Check, ExecutionResult } from '~/shared/models/result.model';
import { findingsOf, ReportSection, requirementRows } from './requirement-groups';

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

function check(id: string, status: Check['status'] = 'PASS', changes: Partial<Check> = {}): Check {
  return {
    id,
    group: id.split('.')[0].toUpperCase() as Check['group'],
    status,
    description: `Rule ${id}`,
    expected: '',
    actual: `found ${id}`,
    evidence: 'BOTH',
    offenders: [],
    offenderCount: 0,
    hint: null,
    ...changes,
  };
}
const ALL = Object.entries(KNOWN).flatMap(([group, names]) =>
  names.map((name) => check(`${group}.${name}`)),
);

function rowsOf(checks: Check[]) {
  return SECTIONS.flatMap((section) => requirementRows(checks, section).rows);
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

  it('claims nothing about a requirement without any check in the result', () => {
    const board = requirementRows([check('reservation.unique-space')], 'FUNCTIONAL').rows.find(
      ({ id }) => id === 'availability',
    )!;

    expect(board.status).toBe('NOT_VERIFIED');
    expect(board.counts).toBe('this result has no check for it');
  });

  it('says beside a pass what the checks do not cover', () => {
    const rows = rowsOf(ALL);
    const gap = (id: string) => rows.find((row) => row.id === id)!.gap;

    expect(gap('reservations')).toContain('without enough money');
    expect(gap('payments')).toContain('at the moment of the reservation');
    expect(gap('availability')).toContain('licence plate');
    expect(gap('arrival-order')).toContain('needs a review');
    expect(gap('double-booking')).toBeNull();
  });
});

describe('findingsOf', () => {
  const execution = (id: string, checks: Check[]) =>
    ({ workload: { id }, checks }) as unknown as ExecutionResult;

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

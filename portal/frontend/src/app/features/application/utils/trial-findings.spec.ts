import { RunResult } from '../../../shared/models/result.model';
import { JsonValue } from './json-document';
import { trialFindings } from './trial-findings';

const OUTCOMES = {
  SUCCESS: 0,
  REJECTED: 0,
  PENDING: 0,
  CAPACITY_ERROR: 0,
  TECHNICAL_ERROR: 0,
  UNKNOWN: 0,
};

const CONFIGURATION: JsonValue = {
  operations: {
    reserve: {
      outcomes: [
        { as: 'SUCCESS', status: [201] },
        { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [409] },
        { as: 'REJECTED', reason: 'ALREADY_HAS_SPACE', status: [422] },
        { as: 'CAPACITY_ERROR', status: [429, 503] },
      ],
    },
    spaces: { outcomes: [{ as: 'SUCCESS', status: [200] }] },
    deposit: { outcomes: [{ as: 'SUCCESS', status: [200] }] },
  },
};

function result(
  byOperation: Record<string, unknown>,
  checks: unknown[] = [],
  problems: string[] = [],
): RunResult {
  return {
    problems,
    executions: [{ metrics: { byOperation }, checks }],
  } as unknown as RunResult;
}

function metrics(submitted: number, outcomes: object, rejectionReasons = {}) {
  return { submitted, outcomes: { ...OUTCOMES, ...outcomes }, rejectionReasons };
}

describe('trialFindings', () => {
  it('lists the cases that occurred, and those that did not occur as not tested', () => {
    const findings = trialFindings(
      result({
        reserve: metrics(30, { SUCCESS: 20, REJECTED: 10 }, { SPACE_TAKEN: 10 }),
        spaces: metrics(8, { SUCCESS: 8 }),
        deposit: metrics(0, {}),
      }),
      CONFIGURATION,
    );

    const [reserve, spaces, deposit] = findings.operations;
    expect(reserve.observed).toEqual([
      { label: 'Reserved', count: 20 },
      { label: 'Space already taken', count: 10 },
    ]);
    expect(reserve.unobserved).toEqual([
      'User or vehicle already has a reservation',
      'Too much load',
    ]);
    expect(spaces.unobserved).toEqual([]);
    expect(deposit.sent).toBe(0);
    expect(deposit.unobserved).toEqual(['Deposited']);
    expect(findings.problems).toEqual([]);
  });

  it('names answers that fit no case and requests without an answer, with the place to look', () => {
    const findings = trialFindings(
      result({
        reserve: metrics(30, { SUCCESS: 10, TECHNICAL_ERROR: 19, UNKNOWN: 1 }),
      }),
      CONFIGURATION,
    );

    expect(findings.problems).toEqual([
      {
        text: 'Reserve a space: 19 answers fit no case of your setup.',
        hint: expect.any(String),
        place: {
          step: 'apis',
          label: 'Reserve a space',
          query: { api: 'reserve', part: 'responses' },
        },
      },
      {
        text: 'Reserve a space: 1 request got no answer.',
        hint: expect.any(String),
        place: { step: 'connection', label: 'Connection', query: {} },
      },
    ]);
  });

  it('shows failed and incomplete checks of the worker, and its problems, without deciding again', () => {
    const findings = trialFindings(
      result(
        {},
        [
          { group: 'RESERVATION', status: 'PASS', description: 'One space each', actual: '' },
          {
            group: 'FINANCIAL',
            status: 'FAIL',
            description: 'Each deposit is booked once',
            actual: '2 deposits are missing',
            hint: 'Check the amount',
          },
          { group: 'PERFORMANCE', status: 'NOT_APPLICABLE', description: 'Backlog', actual: '' },
          {
            group: 'CLEANUP',
            status: 'INCOMPLETE',
            description: 'Cleanup',
            actual: '',
            hint: null,
          },
        ],
        ['The audit did not answer'],
      ),
      CONFIGURATION,
    );

    expect(findings.problems.map(({ text }) => text)).toEqual([
      'Each deposit is booked once: 2 deposits are missing',
      'Cleanup',
      'The audit did not answer',
    ]);
    expect(findings.problems[0].place?.query).toEqual({ api: 'deposit', part: 'request' });
    expect(findings.problems[2].place).toBeNull();
  });

  it('reports nothing as observed when the load was not reached', () => {
    const findings = trialFindings(
      { problems: [], executions: [{ metrics: null, checks: [] }] } as unknown as RunResult,
      CONFIGURATION,
    );

    expect(findings.operations.every(({ observed }) => observed.length === 0)).toBe(true);
    expect(findings.operations[0].unobserved).toHaveLength(4);
  });
});

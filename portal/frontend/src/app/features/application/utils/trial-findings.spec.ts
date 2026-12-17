import { Completion, RunResult } from '../../../shared/models/result.model';
import { RunCases } from '../../../shared/models/run.model';
import { trialFindings } from './trial-findings';

const OUTCOMES = {
  SUCCESS: 0,
  REJECTED: 0,
  PENDING: 0,
  CAPACITY_ERROR: 0,
  TECHNICAL_ERROR: 0,
  UNKNOWN: 0,
};

/** The cases the trial tested, as the backend gives them: only their meaning. */
const CASES: RunCases = {
  runId: 't1',
  outdated: false,
  operations: {
    reserve: [
      { as: 'SUCCESS', reason: null },
      { as: 'REJECTED', reason: 'SPACE_TAKEN' },
      { as: 'REJECTED', reason: 'ALREADY_HAS_SPACE' },
      { as: 'CAPACITY_ERROR', reason: null },
    ],
    spaces: [{ as: 'SUCCESS', reason: null }],
    deposit: [{ as: 'SUCCESS', reason: null }],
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
      CASES,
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
      CASES,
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
      CASES,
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
      CASES,
    );

    expect(findings.operations.every(({ observed }) => observed.length === 0)).toBe(true);
    expect(findings.operations[0].unobserved).toHaveLength(4);
  });

  /** An application that accepted 210 reservations, decided them later, and whose audit explained every one. */
  const LATER: RunCases = {
    ...CASES,
    operations: {
      reserve: [
        { as: 'PENDING', reason: null },
        { as: 'CAPACITY_ERROR', reason: null },
      ],
    },
  };

  it('counts accepted requests as observed, also when their results are known by now', () => {
    const trial = result({
      reserve: metrics(210, { SUCCESS: 45, REJECTED: 165 }, { SPACE_TAKEN: 165 }),
    });
    trial.executions[0].metrics!.completion = {
      byOperation: { reserve: { accepted: 210, completed: 210 } },
    } as unknown as Completion;

    const [reserve] = trialFindings(trial, LATER).operations;

    expect(reserve.observed).toEqual([{ label: 'Accepted, the result follows later', count: 210 }]);
    expect(reserve.unobserved).toEqual(['Too much load']);
  });

  it('lists accepted requests as not tested when every answer was final', () => {
    const trial = result({ reserve: metrics(210, { SUCCESS: 210 }) });

    expect(trialFindings(trial, LATER).operations[0].unobserved).toEqual([
      'Accepted, the result follows later',
      'Too much load',
    ]);
  });

  it('tells direct refusals from those that followed later, and a failed job from an answer that fits no case', () => {
    const hybrid: RunCases = {
      ...CASES,
      operations: {
        reserve: [
          { as: 'PENDING', reason: null },
          { as: 'REJECTED', reason: 'SPACE_TAKEN' },
          { as: 'REJECTED', reason: 'ALREADY_HAS_SPACE' },
        ],
      },
    };
    const trial = result({
      reserve: metrics(
        210,
        { SUCCESS: 47, REJECTED: 162, TECHNICAL_ERROR: 1 },
        { SPACE_TAKEN: 4, ALREADY_HAS_SPACE: 158 },
      ),
    });
    trial.executions[0].metrics!.completion = {
      byOperation: {
        reserve: {
          accepted: 52,
          outcomes: { SUCCESS: 47, REJECTED: 4, TECHNICAL_ERROR: 1 },
          rejectionReasons: { SPACE_TAKEN: 4 },
        },
      },
    } as unknown as Completion;

    const [reserve] = trialFindings(trial, hybrid).operations;

    expect(reserve.observed).toEqual([
      { label: 'Accepted, the result follows later', count: 52 },
      { label: 'User or vehicle already has a reservation', count: 158 },
    ]);
    expect(reserve.unobserved).toEqual(['Space already taken']);
    expect(reserve.unmatched).toBe(0);
  });
});

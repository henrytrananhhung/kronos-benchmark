import {
  Check,
  CompletionPart,
  OperationMetrics,
  Outcome,
  RunResult,
} from '../../../shared/models/result.model';
import { RunCases } from '../../../shared/models/run.model';
import { OperationName, operationOf, OPERATIONS } from '../../../shared/models/operations';
import { JsonValue } from './json-document';
import { CASES, meaningOf } from './response-cases';
import { ApiPart, EntryStep } from './setup';

/** A place in the setup where a finding can probably be corrected. */
export interface SetupPlace {
  step: EntryStep;
  label: string;
  query: { api?: OperationName; part?: ApiPart };
}

export interface ObservedCase {
  label: string;
  count: number;
}

export interface TrialOperation {
  name: OperationName;
  label: string;
  sent: number;
  /** Cases of the setup that occurred, with their number. */
  observed: ObservedCase[];
  /** Cases of the setup that did not occur. They were not tested. */
  unobserved: string[];
  /** Answers that fit no case of the setup. */
  unmatched: number;
  /** Requests without an answer: no connection, or the time ran out. */
  unanswered: number;
}

export interface TrialProblem {
  text: string;
  hint: string | null;
  place: SetupPlace | null;
}

export interface TrialFindings {
  operations: TrialOperation[];
  problems: TrialProblem[];
}

const BAD = ['FAIL', 'INCOMPLETE', 'INVALID'];

/**
 * What a trial says about each API, read from result.json. Nothing is decided again: the counts and checks are the
 * worker's. A case of the setup that did not occur is listed as not tested, never as passed.
 *
 * @param cases the response cases the trial really tested, from the backend; not the setup as it is now
 */
export function trialFindings(result: RunResult, cases: RunCases | null): TrialFindings {
  const execution = result.executions[0];
  const byOperation = execution?.metrics?.byOperation ?? {};
  const decidedLater = execution?.metrics?.completion?.byOperation ?? {};
  const operations = OPERATIONS.map(({ name, label }) =>
    operationFindings(name, label, byOperation[name], decidedLater[name], rulesOf(cases, name)),
  );
  const problems: TrialProblem[] = [];
  for (const operation of operations) {
    if (operation.unmatched > 0) {
      problems.push({
        text: `${operation.label}: ${count(operation.unmatched, 'answer fits', 'answers fit')} no case of your setup.`,
        hint: 'Compare the status codes and fields of the cases with what your API really answers.',
        place: apiPlace(operation.name, 'responses', operation.label),
      });
    }
    if (operation.unanswered > 0) {
      problems.push({
        text: `${operation.label}: ${count(operation.unanswered, 'request got', 'requests got')} no answer.`,
        hint: 'Kronos could not connect, or your application did not answer in time. Check the address.',
        place: { step: 'connection', label: 'Connection', query: {} },
      });
    }
  }
  for (const check of execution?.checks ?? []) {
    if (BAD.includes(check.status)) {
      problems.push({
        text: `${check.description}${check.actual ? `: ${check.actual}` : ''}`,
        hint: check.hint,
        place: placeOfCheck(check),
      });
    }
  }
  for (const problem of result.problems) {
    problems.push({ text: problem, hint: null, place: null });
  }
  return { operations, problems };
}

function operationFindings(
  name: OperationName,
  label: string,
  metrics: OperationMetrics | undefined,
  later: CompletionPart | undefined,
  rules: JsonValue[],
): TrialOperation {
  const meanings = [...new Set(rules.map(meaningOf).filter((meaning) => meaning !== ''))];
  const cases = meanings.map((meaning) => ({
    label: CASES[name].find((kind) => kind.meaning === meaning)?.label ?? meaning,
    count: metrics ? countOf(metrics, later, meaning) : 0,
  }));
  return {
    name,
    label,
    sent: metrics?.submitted ?? 0,
    observed: cases.filter(({ count }) => count > 0),
    unobserved: cases.filter(({ count }) => count === 0).map(({ label }) => label),
    unmatched: metrics ? countOf(metrics, later, 'TECHNICAL_ERROR') : 0,
    unanswered: metrics?.outcomes.UNKNOWN ?? 0,
  };
}

/**
 * How often the API answered with a case. The metrics count final outcomes, so accepted requests are there under the
 * result that followed later. They are taken out again. Results that do not have these numbers yet keep the total.
 */
function countOf(
  metrics: OperationMetrics,
  later: CompletionPart | undefined,
  meaning: string,
): number {
  if (meaning === 'PENDING') {
    return later?.accepted ?? 0;
  }
  const [outcome, reason] = meaning.split(':');
  if (reason !== undefined) {
    return (metrics.rejectionReasons[reason] ?? 0) - (later?.rejectionReasons?.[reason] ?? 0);
  }
  const name = outcome as Outcome;
  return (metrics.outcomes[name] ?? 0) - (later?.outcomes?.[name] ?? 0);
}

function rulesOf(cases: RunCases | null, name: OperationName): JsonValue[] {
  return (cases?.operations[name] ?? []).map(({ as, reason }) => ({ as, reason }));
}

/** Only a likely place: a check says what is wrong, not where the setup differs from the application. */
function placeOfCheck(check: Check): SetupPlace | null {
  switch (check.group) {
    case 'RESERVATION':
      return apiPlace('reserve', 'responses', operationOf('reserve').label);
    case 'FINANCIAL':
      return apiPlace('deposit', 'request', operationOf('deposit').label);
    case 'RECONCILIATION':
      return apiPlace('reserve', 'id', operationOf('reserve').label);
    case 'CLEANUP':
      return { step: 'connection', label: 'Connection', query: {} };
    default:
      return null;
  }
}

function apiPlace(api: OperationName, part: ApiPart, label: string): SetupPlace {
  return { step: 'apis', label, query: { api, part } };
}

function count(value: number, one: string, many: string): string {
  return `${value} ${value === 1 ? one : many}`;
}

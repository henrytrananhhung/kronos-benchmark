import {
  Check,
  CompletionPart,
  ExecutionResult,
  OperationMetrics,
  Outcome,
  RunResult,
} from '~/shared/models/result.model';
import { RunCases } from '~/shared/models/run.model';
import { OperationName, operationOf, OPERATIONS } from '~/shared/models/operations';
import { statusesOf } from '~/shared/utils/error-statuses';
import { count } from '~/shared/utils/numbers';
import { signsInWords } from '~/shared/utils/signed';
import { JsonValue } from './json-document';
import { CASES, meaningOf } from './response-cases';
import { ApiPart, EntryStep } from './setup';
import { hintFor } from './troubleshooting';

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
  /** Cases of which an older result does not say how often the API answered with them, or whether at all. */
  unavailable: string[];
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
/** An answer that fits no case. Accepted work that failed ends with it too. */
const NO_CASE = 'TECHNICAL_ERROR';
/** The audit never reports these for accepted work. */
const ALWAYS_AT_ONCE = ['CAPACITY_ERROR', 'UNKNOWN'];

type Finals = {
  outcomes: Partial<Record<Outcome, number>>;
  rejectionReasons: Record<string, number>;
};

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
    operationFindings(
      name,
      label,
      byOperation[name],
      acceptedBy(execution, name),
      decidedLater[name],
      rulesOf(cases, name),
    ),
  );
  const problems: TrialProblem[] = [];
  for (const operation of operations) {
    if (operation.unmatched > 0) {
      const statuses = statusesOf(byOperation[operation.name], NO_CASE).filter(
        (found) => found.count > 0,
      );
      const seen = statuses.map(({ status, count }) => `HTTP ${status}: ${count}`).join(', ');
      problems.push({
        text: `${operation.label}: ${count(operation.unmatched, 'answer fits', 'answers fit')} no case of your setup${seen && ` (${seen})`}.`,
        hint: hintFor(Number(statuses[0]?.status ?? 0)),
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
        text: signsInWords(`${check.description}${check.actual ? `: ${check.actual}` : ''}`),
        hint: check.hint && signsInWords(check.hint),
        place: placeOfCheck(check),
      });
    }
  }
  for (const problem of result.problems) {
    problems.push({ text: signsInWords(problem), hint: null, place: null });
  }
  return { operations, problems };
}

function operationFindings(
  name: OperationName,
  label: string,
  metrics: OperationMetrics | undefined,
  acceptedOrUnknown: number | undefined,
  later: CompletionPart | undefined,
  rules: JsonValue[],
): TrialOperation {
  const meanings = [...new Set(rules.map(meaningOf).filter((meaning) => meaning !== ''))];
  // An API without such a rule cannot have accepted anything.
  const accepted = meanings.length > 0 && !meanings.includes('PENDING') ? 0 : acceptedOrUnknown;
  const answered = (meaning: string) =>
    metrics ? countOf(metrics, accepted, later, meaning, meanings) : 0;
  const cases = meanings.map((meaning) => ({
    label: CASES[name].find((kind) => kind.meaning === meaning)?.label ?? meaning,
    count: answered(meaning),
  }));
  const unmatched = answered(NO_CASE);
  return {
    name,
    label,
    sent: metrics?.submitted ?? 0,
    observed: cases.flatMap(({ label, count }) => (count ? [{ label, count }] : [])),
    unobserved: cases.filter(({ count }) => count === 0).map(({ label }) => label),
    unavailable: [...cases, { label: 'Answers that fit no case', count: unmatched }]
      .filter(({ count }) => count === undefined)
      .map(({ label }) => label),
    unmatched: unmatched ?? 0,
    unanswered: metrics?.outcomes.UNKNOWN ?? 0,
  };
}

/** How many requests each API accepted for later. Undefined when some were, but the result has no such number. */
function acceptedBy(
  execution: ExecutionResult | undefined,
  name: OperationName,
): number | undefined {
  const completion = execution?.metrics?.completion;
  if (completion) {
    return completion.byOperation[name]?.accepted ?? 0;
  }
  const check = execution?.checks.find(({ id }) => id === 'reconciliation.pending');
  return check && check.status !== 'NOT_APPLICABLE' ? undefined : 0;
}

/**
 * How often the API answered with a case. The metrics count final outcomes, so accepted requests are there under the
 * result that followed later, and are taken out again. Older results do not say what became of the accepted requests.
 * For them, the number is given only when it follows from the others, and is undefined otherwise.
 */
function countOf(
  metrics: OperationMetrics,
  accepted: number | undefined,
  later: CompletionPart | undefined,
  meaning: string,
  meanings: string[],
): number | undefined {
  if (meaning === 'PENDING') {
    return accepted;
  }
  const total = totalOf(metrics, meaning);
  if (total === 0 || accepted === 0 || ALWAYS_AT_ONCE.includes(meaning)) {
    return total;
  }
  if (later?.outcomes && later.rejectionReasons) {
    return total - totalOf(later as Finals, meaning);
  }
  if (accepted === undefined) {
    return undefined;
  }
  // What the API answered at once, without the cases that are known.
  const atOnce = ALWAYS_AT_ONCE.reduce(
    (rest, known) => rest - totalOf(metrics, known),
    metrics.submitted - accepted,
  );
  if (atOnce === 0) {
    return 0;
  }
  // Only an answer that fits no case is possible without a rule.
  const possible = [...meanings, NO_CASE].filter(
    (other) =>
      other !== 'PENDING' && !ALWAYS_AT_ONCE.includes(other) && totalOf(metrics, other) > 0,
  );
  return meanings.length > 0 && possible.length === 1 && atOnce > 0 && atOnce <= total
    ? atOnce
    : undefined;
}

function totalOf({ outcomes, rejectionReasons }: Finals, meaning: string): number {
  const [outcome, reason] = meaning.split(':');
  return (reason === undefined ? outcomes[outcome as Outcome] : rejectionReasons[reason]) ?? 0;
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

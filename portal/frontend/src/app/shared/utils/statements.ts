import { LastRun } from '../models/application.model';
import { Verdict } from '../models/run.model';

/** What is known about an earlier run. A run says nothing about later changes inside the application. */
export interface RunStatement {
  /** For the status indicator. */
  status: string;
  label: string;
  /** Whether the run passed and still belongs to the saved setup. */
  current: boolean;
  run: LastRun | null;
}

export const VERDICT_WORDS: Record<Verdict, string> = {
  PASS: 'Passed',
  FAIL: 'Not passed',
  INCOMPLETE: 'Result incomplete',
  INVALID: 'Needs review',
};
const OFFICIAL = { race: 'Race', sustained: 'Sustained load', full: 'Full benchmark' };

export function trialStatement(runs: LastRun[]): RunStatement {
  const run = runs.find(({ preset }) => preset === 'trial') ?? null;
  return run
    ? statement(run, VERDICT_WORDS[run.verdict])
    : { status: 'NOT_STARTED', label: 'Not run', current: false, run: null };
}

/** One statement for each official workload that has been run. A trial or a custom benchmark is never one. */
export function officialStatements(runs: LastRun[]): RunStatement[] {
  return runs
    .filter(({ preset }) => preset in OFFICIAL)
    .map((run) =>
      statement(
        run,
        `${OFFICIAL[run.preset as keyof typeof OFFICIAL]}: ${VERDICT_WORDS[run.verdict]}`,
      ),
    );
}

function statement(run: LastRun, label: string): RunStatement {
  return run.outdated
    ? { status: 'OUTDATED', label: `${label}, before the last change`, current: false, run }
    : { status: run.verdict, label, current: run.verdict === 'PASS', run };
}

/** One of the four questions that are never mixed: setup, request previews, integration trial, official benchmark. */
export interface Statement {
  title: string;
  status: string;
  label: string;
  means: string;
  doesNotMean: string;
  /** When the run was started. A run says nothing about later changes inside the application. */
  at: string | null;
  /** Where to continue, if anywhere. */
  action: { label: string; route: string[]; query: Record<string, string | undefined> } | null;
}

/** What Java's validation says about the setup. */
export function setupStatement(missing: number, wrong: number): Omit<Statement, 'action'> {
  const parts = [
    missing > 0 ? `${missing} missing` : '',
    wrong > 0 ? `${wrong} to correct` : '',
  ].filter(Boolean);
  return {
    title: 'Is the setup complete?',
    status: wrong > 0 ? 'PROBLEM' : missing > 0 ? 'INCOMPLETE' : 'OK',
    label: parts.length === 0 ? 'Complete' : parts.join(', '),
    means: 'Kronos has everything it needs to build the requests and check the results.',
    doesNotMean: 'That your application behaves as described.',
    at: null,
  };
}

/** What Java's request builder could build. Nothing is sent for a preview. */
export function previewStatement(
  built: number,
  total: number,
  illustrative: boolean,
): Omit<Statement, 'action'> {
  return {
    title: 'Can the requests be built?',
    status: built === total ? 'OK' : 'INCOMPLETE',
    label: `${built} of ${total} can be built${illustrative ? ', some with example values' : ''}`,
    means: illustrative
      ? 'Kronos builds each request. Without a pasted Seed response, it uses example values, so types may differ.'
      : 'Kronos builds each request from your pasted Seed response.',
    doesNotMean: 'That your application accepts the requests. Nothing has been sent.',
    at: null,
  };
}

/** The last trial, from its result.json. */
export function trialSummary(runs: LastRun[]): Omit<Statement, 'action'> {
  const trial = trialStatement(runs);
  return {
    title: 'Has a trial passed?',
    status: trial.status,
    label: trial.label,
    means: 'Your application behaved as described in a few requests, with seed, audit and cleanup.',
    doesNotMean:
      'Anything about performance or behaviour under load. Rare cases may not have occurred.',
    at: trial.run?.requestedAt ?? null,
  };
}

/** The last official runs, one line for each preset, from their result.json. */
export function officialSummary(runs: LastRun[]): Omit<Statement, 'action'> {
  const official = officialStatements(runs);
  const latest =
    official
      .map(({ run }) => run!.requestedAt)
      .sort()
      .at(-1) ?? null;
  return {
    title: 'Has an official benchmark passed?',
    status:
      official.length === 0
        ? 'NOT_STARTED'
        : official.every(({ current }) => current)
          ? 'PASS'
          : (official.find(({ status }) => status !== 'PASS')?.status ?? 'PASS'),
    label: official.length === 0 ? 'Not run' : official.map(({ label }) => label).join(' · '),
    means: 'The result of an official workload. Its report says whether it is provisional.',
    doesNotMean: 'A final approval. Limits that are still proposals keep a result provisional.',
    at: latest,
  };
}

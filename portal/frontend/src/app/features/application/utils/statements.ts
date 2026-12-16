import { LastRun } from '../../../shared/models/application.model';
import { Verdict } from '../../../shared/models/run.model';

/** What is known about an earlier run. A run says nothing about later changes inside the application. */
export interface RunStatement {
  /** For the status indicator. */
  status: string;
  label: string;
  /** Whether the run passed and still belongs to the saved setup. */
  current: boolean;
  run: LastRun | null;
}

const WORDS: Record<Verdict, string> = {
  PASS: 'Passed',
  FAIL: 'Not passed',
  INCOMPLETE: 'Result incomplete',
  INVALID: 'Load not delivered',
};
const OFFICIAL = { race: 'Race', sustained: 'Sustained load', full: 'Full benchmark' };

export function trialStatement(runs: LastRun[]): RunStatement {
  const run = runs.find(({ preset }) => preset === 'trial') ?? null;
  return run
    ? statement(run, WORDS[run.verdict])
    : { status: 'NOT_STARTED', label: 'Not run', current: false, run: null };
}

/** One statement for each official workload that has been run. */
export function officialStatements(runs: LastRun[]): RunStatement[] {
  return runs
    .filter(({ preset }) => preset !== 'trial')
    .map((run) =>
      statement(run, `${OFFICIAL[run.preset as keyof typeof OFFICIAL]}: ${WORDS[run.verdict]}`),
    );
}

function statement(run: LastRun, label: string): RunStatement {
  return run.outdated
    ? { status: 'OUTDATED', label: `${label}, before the last change`, current: false, run }
    : { status: run.verdict, label, current: run.verdict === 'PASS', run };
}

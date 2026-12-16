import { LastRun } from '../models/application.model';
import {
  officialStatements,
  officialSummary,
  previewStatement,
  setupStatement,
  trialStatement,
  trialSummary,
} from './statements';

function run(changes: Partial<LastRun>): LastRun {
  return {
    runId: 'r1',
    preset: 'trial',
    requestedAt: '2026-12-16T10:00:00Z',
    verdict: 'PASS',
    outdated: false,
    ...changes,
  };
}

describe('statements', () => {
  it('says that nothing has been run', () => {
    expect(trialStatement([])).toMatchObject({ label: 'Not run', current: false });
    expect(trialStatement([run({ preset: 'race' })]).label).toBe('Not run');
    expect(officialStatements([run({})])).toEqual([]);
  });

  it('does not count a passed trial after the setup was changed', () => {
    expect(trialStatement([run({})])).toMatchObject({ status: 'PASS', current: true });
    expect(trialStatement([run({ outdated: true })])).toMatchObject({
      status: 'OUTDATED',
      label: 'Passed, before the last change',
      current: false,
    });
  });

  it.each([
    ['FAIL', 'Race: Not passed'],
    ['INCOMPLETE', 'Race: Result incomplete'],
    ['INVALID', 'Race: Load not delivered'],
  ] as const)('never presents %s as passed', (verdict, label) => {
    expect(officialStatements([run({ preset: 'race', verdict })])).toMatchObject([
      { status: verdict, label, current: false },
    ]);
  });
});

describe('the four statements', () => {
  it('never presents an incomplete setup or missing previews as complete', () => {
    expect(setupStatement(0, 0)).toMatchObject({ status: 'OK', label: 'Complete' });
    expect(setupStatement(2, 1)).toMatchObject({
      status: 'PROBLEM',
      label: '2 missing, 1 to correct',
    });
    expect(setupStatement(3, 0).status).toBe('INCOMPLETE');
    expect(previewStatement(5, 6, false)).toMatchObject({
      status: 'INCOMPLETE',
      label: '5 of 6 can be built',
    });
    expect(previewStatement(6, 6, true).label).toBe(
      '6 of 6 can be built, some with example values',
    );
  });

  it('shows the time of the last trial, and an outdated trial as outdated', () => {
    expect(trialSummary([])).toMatchObject({ status: 'NOT_STARTED', at: null });
    expect(trialSummary([run({ outdated: true })])).toMatchObject({
      status: 'OUTDATED',
      at: '2026-12-16T10:00:00Z',
    });
  });

  it('keeps each official preset apart and never passes when one did not pass', () => {
    expect(officialSummary([run({})])).toMatchObject({ status: 'NOT_STARTED', label: 'Not run' });
    const both = officialSummary([
      run({ preset: 'race', requestedAt: '2026-12-16T11:00:00Z' }),
      run({ preset: 'sustained', verdict: 'INVALID' }),
    ]);
    expect(both).toMatchObject({
      status: 'INVALID',
      label: 'Race: Passed · Sustained load: Load not delivered',
      at: '2026-12-16T11:00:00Z',
    });
  });

  it('never counts a custom benchmark as official, even when it passed', () => {
    const runs = [run({ preset: 'custom' }), run({ preset: 'race', verdict: 'FAIL' })];

    expect(officialStatements([run({ preset: 'custom' })])).toEqual([]);
    expect(officialSummary(runs)).toMatchObject({ status: 'FAIL', label: 'Race: Not passed' });
  });
});

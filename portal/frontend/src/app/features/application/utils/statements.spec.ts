import { LastRun } from '../../../shared/models/application.model';
import { officialStatements, trialStatement } from './statements';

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

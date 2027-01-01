import { convertToParamMap } from '@angular/router';
import { RunSummary } from '~/shared/models/run.model';
import {
  filterRuns,
  filtersOf,
  isFiltered,
  lastMinute,
  NO_FILTERS,
  Period,
  queryOf,
  rangeOf,
  RunFilters,
  UNKNOWN_OWNER,
} from './run-filters';

/** Thursday, in the time zone of the browser. */
const NOW = new Date(2026, 11, 31, 15, 30);
const ANNA = 'anna@example.org';
const BEN = 'ben@example.org';

function run(runId: string, changes: Partial<RunSummary> = {}): RunSummary {
  return {
    runId,
    applicationId: 'team-x',
    applicationName: 'Parking of Team X',
    preset: 'trial',
    category: 'TRIAL',
    requestedAt: NOW.toISOString(),
    state: 'FINISHED',
    verdict: 'PASS',
    owner: ANNA,
    ...changes,
  } as RunSummary;
}

const at = (...time: [number, number, number, number, number, number?, number?]) =>
  new Date(...time).toISOString();

function found(runs: RunSummary[], filters: Partial<RunFilters>, now = NOW): string[] {
  const all = { ...NO_FILTERS, ...filters };
  return filterRuns(runs, all, rangeOf(all, now)).map(({ runId }) => runId);
}

describe('filterRuns', () => {
  const runs = [
    run('20261231-1', { preset: 'race', category: 'OFFICIAL', verdict: 'FAIL', owner: ANNA }),
    run('20261231-2', { applicationId: 'garage-7', applicationName: 'City Garage', owner: BEN }),
    run('20261231-3', {
      preset: 'custom',
      category: 'CUSTOM',
      shape: 'RACE',
      verdict: 'FAIL',
      owner: null,
    }),
    run('20261231-6', { preset: 'custom', category: 'CUSTOM', shape: 'SUSTAINED' }),
    run('20261231-4', { state: 'RUNNING', verdict: null }),
    run('20261231-5', {
      applicationId: null,
      applicationName: null,
      preset: null,
      category: null,
      state: 'NOT_STARTED',
      verdict: null,
    }),
  ];

  it('shows every run in the same order without a filter', () => {
    expect(found(runs, {})).toEqual(runs.map(({ runId }) => runId));
  });

  it.each<[string, Partial<RunFilters>, string[]]>([
    ['application', { applicationId: 'garage-7' }, ['20261231-2']],
    ['owner', { owner: BEN }, ['20261231-2']],
    ['owner that is not known', { owner: UNKNOWN_OWNER }, ['20261231-3']],
    ['an owner without a run', { owner: 'carl@example.org' }, []],
    ['verdict', { verdict: 'FAIL' }, ['20261231-1', '20261231-3']],
    ['state of a run without a verdict', { verdict: 'RUNNING' }, ['20261231-4']],
    ['kind', { category: 'OFFICIAL' }, ['20261231-1']],
    ['workload', { workload: 'race' }, ['20261231-1']],
    ['race of a custom benchmark', { workload: 'custom-race' }, ['20261231-3']],
    ['sustained load of a custom one', { workload: 'custom-sustained' }, ['20261231-6']],
    ['name, in any case and with spaces around it', { search: ' city GAR ' }, ['20261231-2']],
    ['application ID', { search: 'garage-7' }, ['20261231-2']],
    ['run ID', { search: '1231-3' }, ['20261231-3']],
    ['several filters together', { verdict: 'FAIL', category: 'CUSTOM' }, ['20261231-3']],
    ['owner and verdict together', { owner: ANNA, verdict: 'FAIL' }, ['20261231-1']],
    ['filters that exclude each other', { applicationId: 'garage-7', verdict: 'FAIL' }, []],
  ])('filters by %s', (_, filters, expected) => {
    expect(found(runs, filters)).toEqual(expected);
  });

  it.each<[Period, string, string]>([
    ['TODAY', at(2026, 11, 31, 0, 0), at(2027, 0, 1, 0, 0)],
    ['YESTERDAY', at(2026, 11, 30, 0, 0), at(2026, 11, 31, 0, 0)],
    ['LAST_7_DAYS', at(2026, 11, 25, 0, 0), at(2027, 0, 1, 0, 0)],
    ['LAST_30_DAYS', at(2026, 11, 2, 0, 0), at(2027, 0, 1, 0, 0)],
  ])('includes the first moment of %s, and excludes the one after its end', (period, from, end) => {
    const moments = [Date.parse(from) - 1, Date.parse(from), Date.parse(end) - 1, Date.parse(end)];
    const four = moments.map((time, i) =>
      run(`${i}`, { requestedAt: new Date(time).toISOString() }),
    );

    expect(found(four, { period })).toEqual(['1', '2']);
  });

  it('includes both ends of a custom range, the last minute as a whole', () => {
    const four = [
      run('before', { requestedAt: at(2026, 11, 20, 8, 59, 59, 999) }),
      run('first', { requestedAt: at(2026, 11, 20, 9, 0) }),
      run('last', { requestedAt: at(2026, 11, 20, 18, 30, 59, 999) }),
      run('after', { requestedAt: at(2026, 11, 20, 18, 31) }),
    ];
    const from = '2026-12-20T09:00';
    const to = '2026-12-20T18:30';

    expect(found(four, { period: 'CUSTOM', from, to })).toEqual(['first', 'last']);
    expect(found(four, { period: 'CUSTOM', from })).toEqual(['first', 'last', 'after']);
    expect(found(four, { period: 'CUSTOM', to })).toEqual(['before', 'first', 'last']);
    expect(found(four, { period: 'CUSTOM' })).toHaveLength(4);
    expect(found(four, { period: 'CUSTOM', from: to, to: from })).toEqual([]);
  });

  it('includes the first and the last day of a range without times as a whole', () => {
    const four = [
      run('before', { requestedAt: at(2026, 11, 17, 23, 59, 59, 999) }),
      run('first', { requestedAt: at(2026, 11, 18, 0, 0) }),
      run('last', { requestedAt: at(2026, 11, 19, 23, 59, 59, 999) }),
      run('after', { requestedAt: at(2026, 11, 20, 0, 0) }),
    ];

    expect(found(four, { period: 'CUSTOM', from: '2026-12-18', to: '2026-12-19' })).toEqual([
      'first',
      'last',
    ]);
    expect(found(four, { period: 'CUSTOM', from: '2026-12-18T00:01', to: '2026-12-19' })).toEqual([
      'last',
    ]);
  });

  it('counts days of the calendar and not 24 hours, also when the clock changes', () => {
    for (const now of [new Date(2026, 2, 29, 12), new Date(2026, 9, 25, 12)]) {
      const { from, before } = rangeOf({ ...NO_FILTERS, period: 'TODAY' }, now);

      const day = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${now.getDate()}`;
      expect(rangeOf({ ...NO_FILTERS, period: 'CUSTOM', from: day, to: day }, now)).toEqual({
        from,
        before,
      });

      expect([from!.getHours(), before!.getHours()]).toEqual([0, 0]);
      expect(before!.getDate()).toBe(now.getDate() + 1);
    }
  });

  it('names the last minute that belongs to a range', () => {
    const today = lastMinute(rangeOf({ ...NO_FILTERS, period: 'TODAY' }, NOW));

    expect(today).toEqual(new Date(2026, 11, 31, 23, 59));
    expect(lastMinute({ from: null, before: null })).toBeNull();
  });
});

describe('the filters in the address', () => {
  const read = (query: Record<string, string>) => filtersOf(convertToParamMap(query));

  it('come back as they were written, and only those that narrow the list are there', () => {
    const filters: RunFilters = {
      search: 'garage & co',
      applicationId: 'team-x',
      owner: '',
      verdict: 'FAIL',
      category: 'CUSTOM',
      workload: 'custom-race',
      period: 'CUSTOM',
      from: '2026-12-20T09:00',
      to: '',
    };

    expect(queryOf(filters)).toEqual({ ...filters, owner: undefined, to: undefined });
    expect(Object.keys(queryOf(filters))).not.toContain('to');
    expect(read(queryOf(filters))).toEqual(filters);
    expect(queryOf(NO_FILTERS)).toEqual({});
    expect(read({})).toEqual(NO_FILTERS);
    expect([isFiltered(filters), isFiltered(NO_FILTERS)]).toEqual([true, false]);
  });

  it('never name an owner, who still counts as a filter', () => {
    const anna = { ...NO_FILTERS, owner: 'anna@example.org' };

    expect(queryOf({ ...anna, verdict: 'FAIL' })).toEqual({ verdict: 'FAIL' });
    expect(Object.keys(queryOf(anna))).toEqual([]);
    expect(isFiltered(anna)).toBe(true);
    expect(read({ owner: 'anna@example.org' })).toEqual(NO_FILTERS);
  });

  it('leave out what somebody has changed into something unknown', () => {
    expect(
      read({
        verdict: 'GREAT',
        category: 'x',
        workload: 'custom',
        period: 'CUSTOM',
        from: 'yesterday',
        to: '2026-99-99T10:00',
        other: '1',
      }),
    ).toEqual(NO_FILTERS);
    expect(read({ to: '2026-12-20' })).toEqual({
      ...NO_FILTERS,
      period: 'CUSTOM',
      to: '2026-12-20',
    });
    expect(read({ period: 'TODAY', from: '2026-12-20T09:00' })).toEqual({
      ...NO_FILTERS,
      period: 'TODAY',
    });
  });
});

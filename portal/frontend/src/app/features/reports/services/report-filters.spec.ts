import { TestBed } from '@angular/core/testing';
import { NO_FILTERS, RunFilters } from '../utils/run-filters';
import { ReportFilters } from './report-filters';

const ANNA = 'anna@example.org';
const BEN = 'ben@example.org';
const CARA = 'cara@example.org';

describe('ReportFilters', () => {
  beforeEach(() => sessionStorage.clear());

  /** A reload of the browser, or a new login in the same tab: everything in memory is gone. */
  function open(account?: string): ReportFilters {
    TestBed.resetTestingModule();
    const filters = TestBed.inject(ReportFilters);
    if (account) {
      filters.signedInAs(account);
    }
    TestBed.tick();
    return filters;
  }
  function choose(filters: ReportFilters, changes: Partial<RunFilters>): void {
    filters.current.update((current) => ({ ...current, ...changes }));
    TestBed.tick();
  }
  const kept = () => JSON.stringify({ ...sessionStorage });

  it('starts without any filter', () => {
    expect(open(ANNA).current()).toEqual(NO_FILTERS);
  });

  it('keeps only the owner for a reload, because the address has all the others', () => {
    choose(open(ANNA), { owner: CARA, verdict: 'FAIL' });

    expect(open(ANNA).current()).toEqual({ ...NO_FILTERS, owner: CARA });
  });

  it('forgets the owner with the reset', () => {
    choose(open(ANNA), { owner: CARA });
    choose(open(ANNA), NO_FILTERS);

    expect(open(ANNA).current()).toEqual(NO_FILTERS);
  });

  it('never gives the choice of one person to the next one in the same tab, or back again', () => {
    choose(open(ANNA), { owner: CARA });

    expect(open(BEN).current()).toEqual(NO_FILTERS);
    expect(kept()).not.toContain(CARA);
    expect(kept()).not.toContain(ANNA);
    expect(open(ANNA).current()).toEqual(NO_FILTERS);
  });

  it('shows no owner until it is known who is signed in, and keeps none', () => {
    choose(open(ANNA), { owner: CARA });

    const unknown = open();
    expect(unknown.current()).toEqual(NO_FILTERS);
    unknown.signedInAs(ANNA);
    expect(unknown.current().owner).toBe(CARA);

    sessionStorage.clear();
    choose(open(), { owner: CARA });
    expect(kept()).toBe('{}');
  });

  it('brings back no owner whose person is not recorded', () => {
    sessionStorage.setItem('kronos.reports.owner', CARA);

    expect(open(ANNA).current()).toEqual(NO_FILTERS);
  });

  it('leaves the filters alone when the page opens again for the same person', () => {
    const filters = open(ANNA);
    choose(filters, { owner: CARA, verdict: 'FAIL' });
    filters.signedInAs(ANNA);

    expect(filters.current()).toEqual({ ...NO_FILTERS, owner: CARA, verdict: 'FAIL' });
    filters.signedInAs(BEN);
    expect(filters.current()).toEqual({ ...NO_FILTERS, verdict: 'FAIL' });
  });
});

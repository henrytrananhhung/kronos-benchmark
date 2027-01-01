import { TestBed } from '@angular/core/testing';
import { NO_FILTERS } from '../utils/run-filters';
import { ReportFilters } from './report-filters';

describe('ReportFilters', () => {
  beforeEach(() => sessionStorage.clear());

  /** A reload of the browser: everything in memory is gone. */
  function reload(): ReportFilters {
    TestBed.resetTestingModule();
    return TestBed.inject(ReportFilters);
  }

  it('starts without any filter', () => {
    expect(reload().current()).toEqual(NO_FILTERS);
  });

  it('keeps only the owner for a reload, because the address has all the others', () => {
    reload().current.set({ ...NO_FILTERS, owner: 'anna@example.org', verdict: 'FAIL' });
    TestBed.tick();

    expect(reload().current()).toEqual({ ...NO_FILTERS, owner: 'anna@example.org' });
  });

  it('forgets the owner with the reset', () => {
    reload().current.set({ ...NO_FILTERS, owner: 'anna@example.org' });
    TestBed.tick();
    TestBed.inject(ReportFilters).current.set(NO_FILTERS);
    TestBed.tick();

    expect(reload().current()).toEqual(NO_FILTERS);
  });
});

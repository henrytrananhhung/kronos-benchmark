import { ComponentFixture, TestBed } from '@angular/core/testing';
import { RunSummary } from '~/shared/models/run.model';
import { NO_FILTERS } from '~/features/reports/utils/run-filters';
import { ReportFiltersComponent } from './report-filters.component';

const RUNS = [
  { applicationId: 'x-2', applicationName: 'Parking' },
  { applicationId: 'x-1', applicationName: 'Parking' },
  { applicationId: 'a', applicationName: 'Airport' },
  { applicationId: 'a', applicationName: 'Airport, its older name' },
  { applicationId: null, applicationName: null },
] as RunSummary[];

describe('ReportFiltersComponent', () => {
  let fixture: ComponentFixture<ReportFiltersComponent>;

  beforeEach(() => {
    vi.useFakeTimers({ now: new Date(2026, 11, 31, 15, 30), toFake: ['Date'] });
    fixture = TestBed.createComponent(ReportFiltersComponent);
    fixture.componentRef.setInput('runs', RUNS);
    fixture.componentRef.setInput('filters', NO_FILTERS);
    fixture.detectChanges();
  });

  afterEach(() => vi.useRealTimers());

  const filters = () => fixture.componentInstance.filters();
  const element = () => fixture.nativeElement as HTMLElement;
  const field = (label: string) =>
    [...element().querySelectorAll('mat-form-field')].find(
      (one) => one.querySelector('mat-label')?.textContent === label,
    )!;
  const reset = () => element().querySelector<HTMLButtonElement>('button[type="button"]')!;

  function options(label: string): HTMLElement[] {
    field(label).querySelector<HTMLElement>('.mat-mdc-select-trigger')!.click();
    fixture.detectChanges();
    return [...document.querySelectorAll<HTMLElement>('mat-option')];
  }

  function choose(label: string, option: string): void {
    options(label)
      .find((one) => one.textContent?.trim() === option)!
      .click();
    fixture.detectChanges();
  }

  function type(input: HTMLInputElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('lists the applications by name, with the ID only where two have the same one', () => {
    expect(options('Application').map((option) => option.textContent?.trim())).toEqual([
      'All',
      'Airport',
      'Parking (x-1)',
      'Parking (x-2)',
    ]);
  });

  it('keeps a chosen application whose last run is gone', () => {
    choose('Application', 'Airport');
    fixture.componentRef.setInput('runs', RUNS.slice(0, 2));
    fixture.detectChanges();

    expect(field('Application').querySelector('.mat-mdc-select-value')?.textContent).toContain('a');
  });

  it('combines the filters and resets all of them at once', () => {
    expect(reset().disabled).toBe(true);

    type(field('Search application or run ID').querySelector('input')!, 'park');
    choose('Verdict', 'Needs review');
    choose('Kind', 'Official');
    choose('Workload', 'custom race');
    choose('Started', 'Last 7 days');

    expect(filters()).toEqual({
      ...NO_FILTERS,
      search: 'park',
      verdict: 'INVALID',
      category: 'OFFICIAL',
      workload: 'custom-race',
      period: 'LAST_7_DAYS',
    });

    reset().click();
    fixture.detectChanges();

    expect(filters()).toEqual(NO_FILTERS);
    expect(element().querySelector('input')!.value).toBe('');
    expect(reset().disabled).toBe(true);
  });

  it('has nothing to reset after a filter was taken back by hand', () => {
    choose('Kind', 'Trial');
    expect(reset().disabled).toBe(false);

    choose('Kind', 'All');
    expect(reset().disabled).toBe(true);
  });

  it('begins a custom range with today, or with the period that was chosen before', () => {
    expect(field('From')).toBeUndefined();

    choose('Started', 'Custom range');
    expect(filters()).toMatchObject({ from: '2026-12-31T00:00', to: '2026-12-31T23:59' });
    expect(field('From').querySelector('input')!.value).toBe('2026-12-31T00:00');

    choose('Started', 'Yesterday');
    expect(filters()).toEqual({ ...NO_FILTERS, period: 'YESTERDAY' });

    choose('Started', 'Custom range');
    expect(filters()).toMatchObject({ from: '2026-12-30T00:00', to: '2026-12-30T23:59' });
  });

  it('takes a complete or an emptied date, but not one that is only half typed', () => {
    choose('Started', 'Custom range');
    const from = field('From').querySelector('input')!;

    type(from, '2026-12-20T09:15');
    expect(filters().from).toBe('2026-12-20T09:15');

    vi.spyOn(from, 'validity', 'get').mockReturnValue({ badInput: true } as ValidityState);
    type(from, '');
    expect(filters().from).toBe('2026-12-20T09:15');

    vi.spyOn(from, 'validity', 'get').mockReturnValue({ badInput: false } as ValidityState);
    type(from, '');
    expect(filters().from).toBe('');
  });
});

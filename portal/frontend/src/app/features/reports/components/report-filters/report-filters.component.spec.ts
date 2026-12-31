import { ComponentFixture, TestBed } from '@angular/core/testing';
import { RunSummary } from '~/shared/models/run.model';
import { NO_FILTERS, rangeOf, RunFilters } from '~/features/reports/utils/run-filters';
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
    show(NO_FILTERS);
    // As the page does: the range follows the filters.
    fixture.componentInstance.filters.subscribe((filters) => show(filters));
  });

  function show(filters: RunFilters): void {
    fixture.componentRef.setInput('filters', filters);
    fixture.componentRef.setInput('range', rangeOf(filters, new Date()));
    fixture.detectChanges();
  }

  afterEach(() => vi.useRealTimers());

  const filters = () => fixture.componentInstance.filters();
  const element = () => fixture.nativeElement as HTMLElement;
  const field = (label: string) =>
    [...element().querySelectorAll('mat-form-field')].find(
      (one) => one.querySelector('mat-label')?.textContent === label,
    )!;
  const reset = () => element().querySelector<HTMLButtonElement>('button.reset')!;
  const more = () => element().querySelector<HTMLButtonElement>('button.more')!;
  const input = (label: string) => field(label).querySelector('input')!;
  const chosen = (group: string) =>
    element().querySelector(`${group} .mat-button-toggle-checked`)?.textContent?.trim();

  function press(target: HTMLElement): void {
    target.click();
    fixture.detectChanges();
  }

  /** Kind and period need one click: every choice is visible. */
  function pick(group: string, label: string): void {
    press(
      [...element().querySelectorAll<HTMLElement>(`${group} button`)].find(
        (one) => one.textContent?.trim() === label,
      )!,
    );
  }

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
    press(more());
    expect(options('Application').map((option) => option.textContent?.trim())).toEqual([
      'All',
      'Airport',
      'Parking (x-1)',
      'Parking (x-2)',
    ]);
  });

  it('keeps a chosen application whose last run is gone', () => {
    press(more());
    choose('Application', 'Airport');
    fixture.componentRef.setInput('runs', RUNS.slice(0, 2));
    fixture.detectChanges();

    expect(field('Application').querySelector('.mat-mdc-select-value')?.textContent).toContain('a');
  });

  it('shows only search, kind, verdict and the dates until more filters are asked for', () => {
    const labels = () =>
      [...element().querySelectorAll('mat-label')].map((label) => label.textContent);

    expect(labels()).toEqual([
      'Search application or run ID',
      'Verdict',
      'Started from',
      'Started to',
    ]);
    expect(chosen('.kinds')).toBe('All kinds');
    expect(chosen('.periods')).toBe('All time');
    expect(more().getAttribute('aria-expanded')).toBe('false');

    press(more());
    expect(labels().slice(4)).toEqual([
      'Application',
      'Workload',
      'Time on the first day',
      'Time on the last day',
    ]);
    expect(more().getAttribute('aria-expanded')).toBe('true');
  });

  it('opens more filters by itself when one of them counts, and says how many do', () => {
    show({ ...NO_FILTERS, applicationId: 'a', period: 'CUSTOM', from: '2026-12-20T09:00' });

    expect(field('Application')).toBeDefined();
    expect(more().textContent?.trim()).toBe('Fewer filters (2)');

    press(more());
    expect(field('Application')).toBeUndefined();
    expect(more().textContent?.trim()).toBe('More filters (2)');
  });

  it('combines the filters and resets all of them at once', () => {
    expect(reset().disabled).toBe(true);

    type(input('Search application or run ID'), 'park');
    pick('.kinds', 'Custom');
    choose('Verdict', 'Needs review');
    pick('.periods', 'Last 7 days');
    press(more());
    choose('Workload', 'custom race');

    expect(filters()).toEqual({
      ...NO_FILTERS,
      search: 'park',
      verdict: 'INVALID',
      category: 'CUSTOM',
      workload: 'custom-race',
      period: 'LAST_7_DAYS',
    });

    press(reset());

    expect(filters()).toEqual(NO_FILTERS);
    expect(input('Search application or run ID').value).toBe('');
    expect([chosen('.kinds'), chosen('.periods')]).toEqual(['All kinds', 'All time']);
    expect(reset().disabled).toBe(true);
  });

  it('has nothing to reset after a filter was taken back by hand', () => {
    pick('.kinds', 'Trial');
    expect(reset().disabled).toBe(false);

    pick('.kinds', 'All kinds');
    expect(reset().disabled).toBe(true);
  });

  it('writes the days of a period into the dates, from where they can be changed', () => {
    expect([input('Started from').value, input('Started to').value]).toEqual(['', '']);

    pick('.periods', 'Last 7 days');
    expect(input('Started from').value).toBe('2026-12-25');
    expect(input('Started to').value).toBe('2026-12-31');
    expect(filters()).toEqual({ ...NO_FILTERS, period: 'LAST_7_DAYS' });

    type(input('Started from'), '2026-12-20');
    expect(filters()).toEqual({
      ...NO_FILTERS,
      period: 'CUSTOM',
      from: '2026-12-20',
      to: '2026-12-31',
    });
    expect(chosen('.periods')).toBeUndefined();
  });

  it('takes one date alone, and is all time again when both are emptied', () => {
    type(input('Started to'), '2026-12-20');
    expect(filters()).toEqual({ ...NO_FILTERS, period: 'CUSTOM', to: '2026-12-20' });

    type(input('Started to'), '');
    expect(filters()).toEqual(NO_FILTERS);
  });

  it('adds a time to a date, and forgets it with the date', () => {
    press(more());
    expect(input('Time on the first day').disabled).toBe(true);

    type(input('Started from'), '2026-12-20');
    type(input('Time on the first day'), '09:15');
    expect(filters().from).toBe('2026-12-20T09:15');

    type(input('Started from'), '2026-12-21');
    expect(filters().from).toBe('2026-12-21T09:15');

    type(input('Time on the first day'), '');
    expect(filters().from).toBe('2026-12-21');

    type(input('Time on the first day'), '10:00');
    type(input('Started from'), '');
    expect(filters()).toEqual(NO_FILTERS);
  });

  it('changes nothing while a date is only half typed', () => {
    type(input('Started from'), '2026-12-20');
    vi.spyOn(input('Started from'), 'validity', 'get').mockReturnValue({
      badInput: true,
    } as ValidityState);
    type(input('Started from'), '');

    expect(filters().from).toBe('2026-12-20');
  });
});

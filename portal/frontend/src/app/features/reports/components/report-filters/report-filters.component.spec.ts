import { ComponentFixture, TestBed } from '@angular/core/testing';
import { RunSummary } from '~/shared/models/run.model';
import { ReportFilters } from '~/features/reports/services/report-filters';
import { NO_FILTERS, rangeOf, RunFilters } from '~/features/reports/utils/run-filters';
import { ReportFiltersComponent } from './report-filters.component';

const ANNA = 'anna@example.org';
const BEN = 'ben@example.org';
const RUNS = [
  { applicationId: 'x-2', applicationName: 'Parking', owner: BEN },
  { applicationId: 'x-1', applicationName: 'Parking', owner: ANNA },
  { applicationId: 'a', applicationName: 'Airport', owner: BEN },
  { applicationId: 'a', applicationName: 'Airport, its older name', owner: BEN },
  { applicationId: null, applicationName: null, owner: null },
] as RunSummary[];

describe('ReportFiltersComponent', () => {
  let fixture: ComponentFixture<ReportFiltersComponent>;

  beforeEach(() => {
    sessionStorage.clear();
    vi.useFakeTimers({ now: new Date(2026, 11, 31, 15, 30), toFake: ['Date'] });
    fixture = TestBed.createComponent(ReportFiltersComponent);
    fixture.componentRef.setInput('runs', RUNS);
    render();
  });

  /** As the page does: the range follows the filters. */
  function render(): void {
    fixture.componentRef.setInput('range', rangeOf(filters(), new Date()));
    fixture.detectChanges();
  }

  function show(filters: RunFilters): void {
    TestBed.inject(ReportFilters).current.set(filters);
    render();
  }

  afterEach(() => vi.useRealTimers());

  const filters = () => TestBed.inject(ReportFilters).current();
  const element = () => fixture.nativeElement as HTMLElement;
  const field = (label: string) =>
    [...element().querySelectorAll('mat-form-field')].find(
      (one) => one.querySelector('mat-label')?.textContent === label,
    )!;
  const reset = () => element().querySelector<HTMLButtonElement>('button.reset')!;
  const more = () => element().querySelector<HTMLButtonElement>('button.more')!;
  const input = (label: string) => field(label).querySelector('input')!;
  const from = () => element().querySelector<HTMLInputElement>('[aria-label="Started from"]')!;
  const to = () => element().querySelector<HTMLInputElement>('[aria-label="Started to"]')!;
  const chosen = (label: string) =>
    field(label).querySelector('.mat-mdc-select-value')?.textContent?.trim();
  const alert = () => element().querySelector('[role="alert"]')?.textContent?.trim();

  function press(target: HTMLElement): void {
    target.click();
    render();
  }

  /** The shortcuts are in the calendar, which one click opens and closes. */
  function pickPeriod(label: string): void {
    press(element().querySelector<HTMLElement>('mat-datepicker-toggle button')!);
    press(
      [...document.querySelectorAll<HTMLElement>('kronos-period-shortcuts button')].find(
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
    render();
  }

  function type(input: HTMLInputElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('input'));
    render();
  }

  /** Types a date and leaves its field. */
  function enter(input: HTMLInputElement, value: string): void {
    type(input, value);
    input.dispatchEvent(new Event('change'));
    render();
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

  it('shows only search, kind, verdict and the dates until more filters are asked for', async () => {
    // A select writes its value a moment after it is drawn.
    await fixture.whenStable();
    render();
    const labels = () =>
      [...element().querySelectorAll('mat-label')].map((label) => label.textContent);

    expect(labels()).toEqual(['Search application or run ID', 'Kind', 'Verdict', 'Started']);
    expect([chosen('Kind'), chosen('Verdict')]).toEqual(['All', 'All']);
    expect(document.querySelector('kronos-period-shortcuts')).toBeNull();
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

  it('counts the owner among the other filters, and lets it go with the reset', () => {
    fixture.componentRef.setInput('severalPeople', true);
    press(more());
    choose('Application', 'Airport');
    press(input('Owner'));
    press(
      [...document.querySelectorAll<HTMLElement>('mat-option')].find(
        (one) => one.textContent?.trim() === BEN,
      )!,
    );

    expect(filters()).toEqual({ ...NO_FILTERS, applicationId: 'a', owner: BEN });
    expect(input('Owner').value).toBe(BEN);
    expect(more().textContent?.trim()).toBe('Fewer filters (2)');

    press(reset());
    expect(filters()).toEqual(NO_FILTERS);
    expect(input('Owner').value).toBe('');
  });

  it('has no owner for one person, unless one narrows the list', () => {
    press(more());
    expect(field('Owner')).toBeUndefined();

    show({ ...NO_FILTERS, owner: BEN });
    expect(input('Owner').value).toBe(BEN);
    expect(more().textContent?.trim()).toBe('Fewer filters (1)');
  });

  it('combines the filters and resets all of them at once', () => {
    expect(reset().disabled).toBe(true);

    type(input('Search application or run ID'), 'park');
    choose('Kind', 'Custom');
    choose('Verdict', 'Needs review');
    pickPeriod('Last 7 days');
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
    expect([chosen('Kind'), chosen('Verdict')]).toEqual(['All', 'All']);
    expect([from().value, to().value]).toEqual(['', '']);
    expect(reset().disabled).toBe(true);
  });

  it('has nothing to reset after a filter was taken back by hand', () => {
    choose('Kind', 'Trial');
    expect(reset().disabled).toBe(false);

    choose('Kind', 'All');
    expect(reset().disabled).toBe(true);
  });

  it('writes the days of a period into the dates, from where they can be changed', () => {
    expect([from().value, to().value]).toEqual(['', '']);

    pickPeriod('Last 7 days');
    expect([from().value, to().value]).toEqual(['25 Dec 2026', '31 Dec 2026']);
    expect(filters()).toEqual({ ...NO_FILTERS, period: 'LAST_7_DAYS' });

    enter(from(), '20/12/2026');
    expect(from().value).toBe('20 Dec 2026');
    expect(filters()).toEqual({
      ...NO_FILTERS,
      period: 'CUSTOM',
      from: '2026-12-20',
      to: '2026-12-31',
    });
  });

  it('marks the chosen period in the calendar', () => {
    pickPeriod('Yesterday');
    press(element().querySelector<HTMLElement>('mat-datepicker-toggle button')!);

    const pressed = document.querySelectorAll('kronos-period-shortcuts [aria-pressed="true"]');
    expect([...pressed].map((one) => one.textContent?.trim())).toEqual(['Yesterday']);
  });

  it('takes a range from the calendar: the first day, then the last', () => {
    const day = (label: string) =>
      document.querySelector<HTMLElement>(`.mat-calendar-body-cell[aria-label="${label}"]`)!;

    pickPeriod('Last 7 days');
    press(element().querySelector<HTMLElement>('mat-datepicker-toggle button')!);
    press(day('3 December 2026'));
    expect(filters()).toEqual({ ...NO_FILTERS, period: 'CUSTOM', from: '2026-12-03' });

    press(day('9 December 2026'));
    expect(filters()).toEqual({
      ...NO_FILTERS,
      period: 'CUSTOM',
      from: '2026-12-03',
      to: '2026-12-09',
    });
  });

  it('takes one date alone, and is all time again when both are emptied', () => {
    enter(to(), '20.12.2026');
    expect(filters()).toEqual({ ...NO_FILTERS, period: 'CUSTOM', to: '2026-12-20' });

    enter(to(), '');
    expect(filters()).toEqual(NO_FILTERS);
  });

  it('adds a time to a date, and forgets it with the date', () => {
    press(more());
    expect(input('Time on the first day').disabled).toBe(true);

    enter(from(), '20/12/2026');
    type(input('Time on the first day'), '09:15');
    expect(filters().from).toBe('2026-12-20T09:15');

    enter(from(), '21/12/2026');
    expect(filters().from).toBe('2026-12-21T09:15');

    type(input('Time on the first day'), '');
    expect(filters().from).toBe('2026-12-21');

    type(input('Time on the first day'), '10:00');
    enter(from(), '');
    expect(filters()).toEqual(NO_FILTERS);
  });

  it('changes nothing while a date is only half typed, also when the runs are read again', () => {
    enter(from(), '20/12/2026');
    type(from(), '3/1');
    fixture.componentRef.setInput('runs', [...RUNS]);
    render();

    expect(from().value).toBe('3/1');
    expect(filters().from).toBe('2026-12-20');
  });

  it('says what is not a date, and shows the one that still counts', () => {
    enter(from(), '20/12/2026');
    enter(from(), '31/02/2026');

    expect(alert()).toContain('“31/02/2026” is not a date.');
    expect(from().value).toBe('20 Dec 2026');
    expect(filters().from).toBe('2026-12-20');

    enter(from(), '20/12/2026');
    expect(alert()).toBeUndefined();
  });

  it('does not make a typed range of a period whose date was only confirmed', () => {
    pickPeriod('Last 7 days');
    enter(from(), '25/12/2026');

    expect(filters()).toEqual({ ...NO_FILTERS, period: 'LAST_7_DAYS' });
  });
});

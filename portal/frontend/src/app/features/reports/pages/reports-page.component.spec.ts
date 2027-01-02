import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { RunsService } from '~/core/services/runs.service';
import { ReportFilters } from '../services/report-filters';
import { NO_FILTERS, RunFilters } from '../utils/run-filters';
import { ReportsPageComponent } from './reports-page.component';

const KEPT = {
  runId: 'r1',
  applicationId: 'team-x',
  baseUrl: 'http://x',
  batchIds: ['b1'],
  state: 'KEPT',
  problem: null,
  problemAt: null,
};

function run(runId: string, changes: object = {}): object {
  return {
    runId,
    applicationId: 'team-x',
    applicationName: 'Team X',
    baseUrl: 'http://x',
    preset: 'trial',
    category: 'TRIAL',
    requestedAt: '2026-12-16T10:00:00Z',
    state: 'FINISHED',
    verdict: 'PASS',
    official: false,
    size: null,
    cleanup: 'KEPT',
    owner: 'local',
    visibility: 'PRIVATE',
    managed: true,
    ...changes,
  };
}

const ANNA = 'anna@example.org';
const BEN = 'ben@example.org';
const CARA = 'cara@example.org';

@Component({ selector: 'kronos-report-stub', template: '' })
class ReportStubComponent {}

describe('ReportsPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReportsPageComponent>;

  beforeEach(() => {
    sessionStorage.clear();
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    open();
  });

  afterEach(() => vi.useRealTimers());

  function open(): void {
    fixture = TestBed.createComponent(ReportsPageComponent);
    fixture.detectChanges();
  }

  /** Answers the newest question about who is signed in, which comes with that for the runs. */
  function answerAs(email: string): void {
    http.match('/api/me').at(-1)!.flush({ email, admin: false, mode: 'IAP' });
  }

  /** Answers the open questions for the signed-in person, the runs and the worker. */
  function answer(runs: object[], pendingCleanups: object[] = [], email = ANNA): void {
    vi.advanceTimersByTime(0);
    answerAs(email);
    http.expectOne('/api/runs').flush(runs);
    http.expectOne('/api/worker').flush({ available: true, busy: false, pendingCleanups });
    fixture.detectChanges();
  }

  /** Refuses the open question for the runs. */
  function refuse(): void {
    http.expectOne('/api/worker');
    http
      .expectOne('/api/runs')
      .flush(
        { code: 'SIGNED_OUT', message: 'You are not signed in', issues: [] },
        { status: 401, statusText: 'Unauthorized' },
      );
    fixture.detectChanges();
  }

  /** The next frame of the browser, in which the page draws the runs it knows. */
  function nextFrame(): void {
    vi.advanceTimersToNextFrame();
    fixture.detectChanges();
  }

  const page = () => fixture.nativeElement as HTMLElement;
  const shown = () =>
    [...page().querySelectorAll('tbody tr')].map((row) => row.querySelector('a')?.textContent);

  it('shows nothing before the first answer, then every run', () => {
    expect(page().querySelector('table')).toBeNull();

    answer([run('r2'), run('r1')], [KEPT]);

    expect(shown()).toEqual(['r2', 'r1']);
    expect(page().querySelectorAll('kronos-pending-cleanup')).toHaveLength(1);
  });

  it('shows what it knew when it is opened again, and then the runs of now', () => {
    answer([run('r1')], [KEPT]);
    fixture.destroy();
    open();
    nextFrame();

    expect(shown()).toEqual(['r1']);
    expect(page().querySelectorAll('kronos-pending-cleanup')).toHaveLength(1);

    answer([run('r2'), run('r1', { cleanup: 'CLEAN' })]);

    expect(shown()).toEqual(['r2', 'r1']);
    expect(page().querySelectorAll('kronos-pending-cleanup')).toHaveLength(0);
  });

  it('draws its heading before the runs it knew, so that a long table does not delay it', () => {
    answer([run('r1')]);
    fixture.destroy();
    open();

    expect(page().querySelector('h1')?.textContent).toBe('Reports');
    expect(page().querySelector('table')).toBeNull();
  });

  it('keeps the runs of now when they arrive before it has drawn those it knew', () => {
    answer([run('r1')]);
    fixture.destroy();
    open();

    answer([run('r2'), run('r1')]);
    nextFrame();

    expect(shown()).toEqual(['r2', 'r1']);
  });

  it('shows only the problem when it may not read the runs any more', () => {
    answer([run('r1')]);
    fixture.destroy();
    open();
    nextFrame();
    expect(shown()).toEqual(['r1']);

    refuse();

    expect(page().textContent).toContain('You are not signed in');
    expect(page().querySelector('table')).toBeNull();
  });

  it('keeps the runs it has read when a later question fails', () => {
    answer([run('r1')]);
    vi.advanceTimersByTime(5_000);
    refuse();

    expect(page().textContent).toContain('You are not signed in');
    expect(shown()).toEqual(['r1']);
  });

  describe('with many runs', () => {
    /** The newest first, as the portal sends them: r120 to r1. The oldest two are of another application. */
    const many = Array.from({ length: 120 }, (_, i) =>
      run(`r${120 - i}`, i < 118 ? {} : { applicationId: 'team-y', applicationName: 'Team Y' }),
    );
    const more = () =>
      [...page().querySelectorAll('button')].find(
        (button) => button.textContent?.trim() === 'Show 50 more',
      );
    const click = (element: HTMLElement | undefined) => {
      element!.click();
      fixture.detectChanges();
    };
    const choose = (application: string) => {
      if (!page().querySelector('#more-filters mat-select')) {
        click(page().querySelector<HTMLElement>('button.more')!);
      }
      click(page().querySelector<HTMLElement>('#more-filters .mat-mdc-select-trigger')!);
      click(
        [...document.querySelectorAll<HTMLElement>('mat-option')].find(
          (option) => option.textContent?.trim() === application,
        ),
      );
    };

    it('shows the newest 50, and 50 more with each click until all are there', () => {
      answer(many);

      expect(shown()).toEqual(Array.from({ length: 50 }, (_, i) => `r${120 - i}`));
      expect(page().textContent).toContain('The newest 50 of 120 runs');

      click(more());
      expect(shown()).toHaveLength(100);
      expect(shown().at(-1)).toBe('r21');

      click(more());
      expect(shown()).toHaveLength(120);
      expect(shown().at(-1)).toBe('r1');
      expect(more()).toBeUndefined();
      expect(page().textContent).not.toContain('The newest');
    });

    it('filters all runs, also those that the table does not show yet', () => {
      answer(many);

      choose('Team Y');

      expect(shown()).toEqual(['r2', 'r1']);
      expect(more()).toBeUndefined();
    });

    it('starts with the newest 50 again when another application is chosen', () => {
      answer(many);
      click(more());

      choose('Team X');

      expect(shown()).toHaveLength(50);
      expect(page().textContent).toContain('The newest 50 of 118 runs');
    });

    it('keeps the length of the list when the runs are read again', () => {
      answer(many);
      click(more());

      vi.advanceTimersByTime(5_000);
      answer([run('r121'), ...many]);

      expect(shown()).toHaveLength(100);
      expect(shown()[0]).toBe('r121');
    });
  });

  describe('with filters', () => {
    const status = () =>
      page().querySelector('p[role="status"]')?.textContent?.replace(/\s+/g, ' ').trim();
    const search = (text: string) => {
      const input = page().querySelector<HTMLInputElement>('input[type="search"]')!;
      input.value = text;
      input.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    const filter = (filters: Partial<RunFilters>) => {
      TestBed.inject(ReportFilters).current.set({ ...NO_FILTERS, ...filters });
      fixture.detectChanges();
    };

    it('counts the runs that fit, says when none does, and asks the portal nothing more', () => {
      answer([run('r2', { applicationName: 'City Garage' }), run('r1')]);
      expect(status()).toBe('2 of 2 runs');

      search('garage');
      expect(shown()).toEqual(['r2']);
      expect(status()).toBe('1 of 2 runs');

      search('nobody');
      expect(status()).toBe('0 of 2 runs');
      expect(page().textContent).toContain('No run fits all of these filters.');
      expect(page().querySelector('table')).toBeNull();
      http.expectNone('/api/runs');
    });

    it('keeps the filters when somebody opens a report and comes back', () => {
      answer([run('r2'), run('r1', { verdict: 'FAIL' })]);
      filter({ verdict: 'FAIL' });
      fixture.destroy();
      open();
      nextFrame();

      expect(shown()).toEqual(['r1']);
      expect(status()).toBe('1 of 2 runs');
    });

    it('filters first and then shows 50 of what is left', () => {
      answer(
        Array.from({ length: 200 }, (_, i) =>
          run(`r${200 - i}`, { verdict: i % 2 ? 'FAIL' : 'PASS' }),
        ),
      );
      filter({ verdict: 'FAIL' });

      expect(shown()).toHaveLength(50);
      expect(shown().slice(0, 2)).toEqual(['r199', 'r197']);
      expect(status()).toBe('100 of 200 runs');
      expect(page().textContent).toContain('The newest 50 of 100 runs');
    });

    describe('of several people', () => {
      const owner = () => page().querySelector('#more-filters')!.textContent;
      const signIn = (mode: string) => {
        http.expectOne('/api/me').flush({ email: ANNA, admin: false, mode });
        fixture.detectChanges();
      };
      const next = (runs: object[], email: string) => {
        vi.advanceTimersByTime(5_000);
        answer(runs, [], email);
      };

      it('filters all runs by their owner, together with the other filters', () => {
        signIn('IAP');
        answer(
          Array.from({ length: 130 }, (_, i) =>
            run(`r${130 - i}`, {
              owner: i % 2 ? 'ben@example.org' : 'anna@example.org',
              verdict: i < 120 ? 'PASS' : 'FAIL',
            }),
          ),
        );
        filter({ owner: 'ben@example.org' });
        expect(owner()).toContain('Owner');
        expect(status()).toBe('65 of 130 runs');
        expect(shown()).toHaveLength(50);
        expect(page().textContent).toContain('The newest 50 of 65 runs');

        filter({ owner: 'ben@example.org', verdict: 'FAIL' });
        expect(shown()).toEqual(['r9', 'r7', 'r5', 'r3', 'r1']);

        page().querySelector<HTMLButtonElement>('button.reset')!.click();
        fixture.detectChanges();
        expect(status()).toBe('130 of 130 runs');
      });

      it('forgets the owner as soon as somebody else has signed in, also in another tab', () => {
        signIn('IAP');
        answer([run('r3', { owner: CARA }), run('r2'), run('r1', { verdict: 'FAIL' })]);
        filter({ owner: CARA });
        next([run('r3', { owner: CARA }), run('r2')], ANNA);
        expect(shown()).toEqual(['r3']);

        next([run('r5', { owner: BEN }), run('r4', { owner: BEN })], BEN);
        expect(shown()).toEqual(['r5', 'r4']);
        expect(page().textContent).not.toContain(CARA);
        expect(JSON.stringify({ ...sessionStorage })).not.toContain(CARA);

        next([run('r3', { owner: CARA }), run('r2')], ANNA);
        expect(status()).toBe('2 of 2 runs');
      });

      it('keeps the other filters for the next person, and the owner of their own', () => {
        signIn('IAP');
        answer([run('r1', { owner: CARA })]);
        filter({ owner: CARA, verdict: 'PASS' });
        next([run('r2', { owner: BEN }), run('r1', { owner: CARA, verdict: 'FAIL' })], BEN);
        expect(shown()).toEqual(['r2']);

        filter({ owner: BEN });
        fixture.destroy();
        open();
        answer([run('r2', { owner: BEN }), run('r1', { owner: CARA })], [], BEN);
        expect(shown()).toEqual(['r2']);
      });

      it('keeps the owner while the question fails, because nobody else has signed in', () => {
        signIn('IAP');
        answer([run('r2'), run('r1', { owner: CARA })]);
        filter({ owner: CARA });
        vi.advanceTimersByTime(5_000);
        refuse();
        next([run('r2'), run('r1', { owner: CARA })], ANNA);

        expect(shown()).toEqual(['r1']);
      });

      it('has no owner where one person uses Kronos', () => {
        signIn('LOCAL');
        answer([run('r1')]);
        page().querySelector<HTMLButtonElement>('button.more')!.click();
        fixture.detectChanges();

        expect(owner()).toContain('Application');
        expect(owner()).not.toContain('Owner');
      });
    });

    it('names the days of a period, and goes on to the next day while it is open', () => {
      vi.setSystemTime(new Date(2026, 11, 31, 23, 59, 58));
      const late = run('r1', { requestedAt: new Date(2026, 11, 31, 23, 0).toISOString() });
      vi.advanceTimersByTime(5_000);
      answer([late]);
      filter({ period: 'TODAY' });
      expect(status()).toContain(
        '0 of 1 runs · started from 1 Jan 2027, 00:00 to 1 Jan 2027, 23:59',
      );

      filter({ period: 'YESTERDAY' });
      expect(shown()).toEqual(['r1']);

      vi.setSystemTime(new Date(2027, 0, 2, 0, 0, 1));
      vi.advanceTimersByTime(5_000);
      answer([late]);
      expect(status()).toContain('0 of 1 runs · started from 1 Jan 2027, 00:00');
    });

    it('says when a range ends before it begins', () => {
      answer([run('r1')]);
      filter({ period: 'CUSTOM', from: '2026-12-20T10:00', to: '2026-12-20T09:00' });

      expect(page().textContent).toContain('The end of the range is before its start.');
      expect(page().querySelector('table')).toBeNull();
    });

    it('does not call a run a trial when its kind is not known', () => {
      answer([run('r1', { preset: null, category: null, verdict: null, state: 'NOT_STARTED' })]);

      expect(page().querySelector('tbody')!.textContent).not.toContain('Trial');
    });
  });

  describe('in the address', () => {
    const PLACE = '/reports?verdict=FAIL&period=LAST_7_DAYS';
    let harness: RouterTestingHarness;

    /** A new visit: nothing is remembered, as after a reload of the browser. */
    async function visit(address: string): Promise<void> {
      fixture.destroy();
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        providers: [
          provideRouter([
            { path: 'reports', component: ReportsPageComponent },
            { path: 'reports/:runId', component: ReportStubComponent },
          ]),
          provideHttpClient(),
          provideHttpClientTesting(),
        ],
      });
      http = TestBed.inject(HttpTestingController);
      harness = await RouterTestingHarness.create();
      await harness.navigateByUrl(address);
    }
    const settle = async () => {
      harness.detectChanges();
      await vi.advanceTimersByTimeAsync(1);
      harness.detectChanges();
    };
    const address = () => TestBed.inject(Router).url;
    const filters = () => TestBed.inject(ReportFilters).current();

    it('reads the filters after a reload', async () => {
      await visit(PLACE);
      await settle();

      expect(filters()).toEqual({ ...NO_FILTERS, verdict: 'FAIL', period: 'LAST_7_DAYS' });
      expect(address()).toBe(PLACE);
    });

    it('follows the filters without a new entry in the history, and is empty after a reset', async () => {
      await visit('/reports');
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl');
      TestBed.inject(ReportFilters).current.set({ ...NO_FILTERS, search: 'garage' });
      await settle();

      expect(address()).toBe('/reports?search=garage');
      expect(navigate).toHaveBeenCalledTimes(1);
      expect(navigate.mock.calls[0][1]).toEqual({ replaceUrl: true, scroll: 'manual' });

      TestBed.inject(ReportFilters).current.set(NO_FILTERS);
      await settle();
      expect(address()).toBe('/reports');
    });

    /** The first answers of a visit. */
    const signIn = async (email: string) => {
      await settle();
      answerAs(email);
      http.expectOne('/api/runs').flush([]);
      http.expectOne('/api/worker').flush({ available: true, busy: false, pendingCleanups: [] });
      await settle();
    };

    it('never names the owner, who stays for a reload and for the way back from a report', async () => {
      const owner = ANNA;
      await visit('/reports?verdict=FAIL');
      await signIn(BEN);
      TestBed.inject(ReportFilters).current.update((current) => ({ ...current, owner }));
      await settle();
      expect(address()).toBe('/reports?verdict=FAIL');

      await harness.navigateByUrl('/reports/r1?verdict=FAIL');
      await harness.navigateByUrl('/reports?verdict=FAIL');
      await settle();
      expect(filters()).toEqual({ ...NO_FILTERS, verdict: 'FAIL', owner });

      await visit(address());
      await signIn(BEN);
      expect(filters()).toEqual({ ...NO_FILTERS, verdict: 'FAIL', owner });
      expect(address()).toBe('/reports?verdict=FAIL');
    });

    it('does not show the next person in the same tab which owner somebody else chose', async () => {
      await visit('/reports');
      await signIn(BEN);
      TestBed.inject(ReportFilters).current.set({ ...NO_FILTERS, owner: ANNA });
      await settle();

      await visit('/reports');
      expect(filters()).toEqual(NO_FILTERS);
      await signIn(CARA);
      expect(filters()).toEqual(NO_FILTERS);
    });

    it('takes no owner from an address, and removes it there', async () => {
      await visit('/reports?verdict=FAIL&owner=anna@example.org');
      await settle();

      expect(filters()).toEqual({ ...NO_FILTERS, verdict: 'FAIL' });
      expect(address()).toBe('/reports?verdict=FAIL');
    });

    it('gets the filters again when a link to Reports leaves them out', async () => {
      await visit(PLACE);
      await settle();
      await harness.navigateByUrl('/reports');
      await settle();

      expect(address()).toBe(PLACE);
    });

    it('goes with a report that is opened, so that a reload there keeps the way back', async () => {
      await visit('/reports?verdict=FAIL');
      await settle();
      await vi.advanceTimersByTimeAsync(0);
      answerAs(ANNA);
      http.expectOne('/api/runs').flush([run('r1', { verdict: 'FAIL' })]);
      http.expectOne('/api/worker').flush({ available: true, busy: false, pendingCleanups: [] });
      await settle();

      const link = harness.routeNativeElement!.querySelector('tbody a')!;
      expect(link.getAttribute('href')).toBe('/reports/r1?verdict=FAIL');
    });
  });

  it('never shows a report again that was just deleted', () => {
    answer([run('r2'), run('r1')]);
    fixture.destroy();
    TestBed.inject(RunsService).delete('r2').subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/runs/r2' }).flush(null);
    open();
    nextFrame();

    expect(page().querySelector('table')).toBeNull();
    answer([run('r1')]);
    expect(shown()).toEqual(['r1']);
  });
});

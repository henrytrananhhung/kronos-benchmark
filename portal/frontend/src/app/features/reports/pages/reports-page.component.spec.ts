import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RunsService } from '~/core/services/runs.service';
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

describe('ReportsPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReportsPageComponent>;

  beforeEach(() => {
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

  /** Answers the open questions for the runs and the worker. */
  function answer(runs: object[], pendingCleanups: object[] = []): void {
    vi.advanceTimersByTime(0);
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

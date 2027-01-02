import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { demoAvailability } from '~/shared/testing/demo-availability';
import { summaryOf } from '~/shared/testing/application-summary';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { TrialSectionComponent } from './trial-section.component';

const CONFIGURATION = JSON.stringify({
  application: { id: 'team-x', baseUrl: 'http://team-x' },
  operations: {
    reserve: {
      outcomes: [
        { as: 'SUCCESS', status: [201] },
        { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [409] },
        { as: 'CAPACITY_ERROR', status: [429] },
      ],
    },
  },
});
/** What the trial tested, from the backend. The editor text is not used for findings. */
const CASES = {
  runId: 't1',
  outdated: false,
  operations: {
    reserve: [
      { as: 'SUCCESS', reason: null },
      { as: 'REJECTED', reason: 'SPACE_TAKEN' },
      { as: 'CAPACITY_ERROR', reason: null },
    ],
  },
};
const WORKER = { available: true, activeRunId: null, blockedApplications: [] };
const OUTCOMES = {
  SUCCESS: 0,
  REJECTED: 0,
  PENDING: 0,
  CAPACITY_ERROR: 0,
  TECHNICAL_ERROR: 0,
  UNKNOWN: 0,
};

describe('TrialSectionComponent', () => {
  let store: ConfigurationStore;
  let http: HttpTestingController;
  let fixture: ComponentFixture<TrialSectionComponent>;
  let element: HTMLElement;
  let navigate: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(ConfigurationStore);
    http = TestBed.inject(HttpTestingController);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  afterEach(() => vi.useRealTimers());

  function open(lastRuns = summaryOf().lastRuns): void {
    store.open('team-x').subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf({ lastRuns }), configuration: CONFIGURATION });
    http.match('/api/previews').forEach((request) => request.flush({}));
  }

  /** Answers every open request for the tested cases, as the page asks again after each save. */
  function answerCases(cases: object): void {
    fixture.detectChanges();
    const runId = (cases as { runId: string }).runId;
    http.match(`/api/runs/${runId}/cases`).forEach((request) => {
      if (!request.cancelled) {
        request.flush(cases);
      }
    });
    fixture.detectChanges();
  }

  function show(run?: string): void {
    fixture = TestBed.createComponent(TrialSectionComponent);
    fixture.componentRef.setInput('run', run);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    vi.advanceTimersByTime(0);
    http.match('/api/worker').forEach((request) => request.flush(WORKER));
    fixture.detectChanges();
  }

  function button(text: string): HTMLButtonElement | undefined {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (candidate) => candidate.textContent?.trim() === text,
    );
  }

  it('explains the trial first and sends nothing before “Start the trial”', () => {
    open();
    show();

    expect(element.textContent).toContain('http://team-x');
    expect(element.textContent).toContain('A trial is not an official benchmark');
    expect(element.textContent).toContain('No trial has run');
    http.expectNone({ method: 'POST', url: '/api/runs' });

    button('Start the trial')!.click();
    // Nothing kept is in the way, so the trial starts without a question.
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([]);

    const request = http.expectOne({ method: 'POST', url: '/api/runs' });
    expect(request.request.body).toEqual({ applicationId: 'team-x', preset: 'trial' });
    request.flush({ run: { runId: 't1', state: 'QUEUED' } });
    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'trial'], {
      queryParams: { app: 'team-x', trial: 't1' },
    });
  });

  it('shows how to start the application of a demo before its trial', () => {
    store.open('demo-async').subscribe();
    http
      .expectOne('/api/applications/demo-async')
      .flush({ summary: summaryOf({ id: 'demo-async' }), configuration: CONFIGURATION });
    show();
    http.expectOne('/api/demo').flush(demoAvailability(true));
    fixture.detectChanges();

    expect(element.querySelector('kronos-demo-start pre')!.textContent).toBe('start demo-async');
    expect(button('Start the trial')!.disabled).toBe(false);
    http.expectNone({ method: 'POST', url: '/api/runs' });
  });

  it('cannot start while changes are not saved', () => {
    open();
    store.set(['application', 'name'], 'Changed');
    show();

    expect(element.textContent).toContain('Save your changes first');
    expect(button('Start the trial')).toBeUndefined();
  });

  it.each([
    ['an older result says what is not available', {}, true],
    [
      'a current result shows every number',
      { outcomes: { SUCCESS: 4, REJECTED: 2 }, rejectionReasons: { SPACE_TAKEN: 2 } },
      false,
    ],
  ])('of an application that also finishes work later, %s', (_, recorded, missing) => {
    open();
    show('t1');
    http.expectOne('/api/runs/t1').flush({
      run: { runId: 't1', state: 'FINISHED', verdict: 'PASS', preset: 'trial' },
    });
    http.expectOne('/api/runs/t1/result').flush({
      runId: 't1',
      verdict: 'PASS',
      startedAt: '2026-12-16T10:00:00Z',
      problems: [],
      executions: [
        {
          checks: [],
          metrics: {
            byOperation: {
              reserve: {
                submitted: 10,
                outcomes: { ...OUTCOMES, SUCCESS: 4, REJECTED: 6 },
                rejectionReasons: { SPACE_TAKEN: 5, ALREADY_HAS_SPACE: 1 },
              },
            },
            completion: { byOperation: { reserve: { accepted: 6, completed: 6, ...recorded } } },
          },
        },
      ],
    });
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: CONFIGURATION });
    answerCases({
      runId: 't1',
      outdated: false,
      operations: {
        reserve: [
          { as: 'PENDING', reason: null },
          { as: 'REJECTED', reason: 'SPACE_TAKEN' },
          { as: 'REJECTED', reason: 'ALREADY_HAS_SPACE' },
        ],
      },
    });

    const reserve = element.querySelector('tbody tr')!.textContent;
    expect(reserve).toContain('✓ Accepted, the result follows later: 6');
    expect(reserve.includes('? Space already taken: not available')).toBe(missing);
    expect(reserve.includes('✓ Space already taken: 3')).toBe(!missing);
    expect(reserve.includes('Every case occurred')).toBe(!missing);
    expect(element.textContent.includes('an earlier version of Kronos')).toBe(missing);
  });

  it('shows per API what occurred, what was not tested, and where to look', () => {
    open();
    show('t1');
    http.expectOne('/api/runs/t1').flush({
      run: { runId: 't1', state: 'FINISHED', verdict: 'FAIL', preset: 'trial' },
      stage: 'PUBLISH',
      workerResponds: true,
      cancellable: false,
      executionCount: 1,
    });
    http.expectOne('/api/runs/t1/result').flush({
      runId: 't1',
      verdict: 'FAIL',
      startedAt: '2026-12-16T10:00:00Z',
      problems: [],
      executions: [
        {
          checks: [],
          metrics: {
            byOperation: {
              reserve: {
                submitted: 30,
                outcomes: { ...OUTCOMES, SUCCESS: 20, REJECTED: 7, TECHNICAL_ERROR: 3 },
                rejectionReasons: { SPACE_TAKEN: 7 },
              },
            },
          },
        },
      ],
    });
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf({
        lastRuns: [
          {
            runId: 't1',
            preset: 'trial',
            requestedAt: '2026-12-16T10:00:00Z',
            verdict: 'FAIL',
            outdated: false,
          },
        ],
      }),
      configuration: CONFIGURATION,
    });
    answerCases(CASES);

    const reserve = element.querySelector('tbody tr')!.textContent;
    expect(reserve).toContain('✓ Reserved: 20');
    expect(reserve).toContain('✓ Space already taken: 7');
    expect(reserve).toContain('Fit no case: 3');
    expect(reserve).toContain('– Too much load');
    expect(element.textContent).toContain('A case that did not occur is not an error');
    expect(element.textContent).toContain('3 answers fit no case');
    const link = element.querySelector<HTMLAnchorElement>('.problems a')!;
    expect(link.getAttribute('href')).toContain('api=reserve');
    expect(link.getAttribute('href')).toContain('part=responses');
    expect(element.textContent).not.toContain('Next: choose a benchmark');
  });

  it('marks a trial as outdated after the setup has changed, and keeps its time', () => {
    const lastRuns = [
      {
        runId: 't1',
        preset: 'trial' as const,
        requestedAt: '2026-12-16T10:00:00Z',
        verdict: 'PASS' as const,
        outdated: true,
      },
    ];
    open(lastRuns);
    show();
    http.expectOne('/api/runs/t1').flush({
      run: { runId: 't1', state: 'FINISHED', verdict: 'PASS', preset: 'trial' },
      stage: 'PUBLISH',
      workerResponds: true,
      cancellable: false,
      executionCount: 1,
    });
    http.expectOne('/api/runs/t1/result').flush({
      runId: 't1',
      verdict: 'PASS',
      startedAt: '2026-12-16T10:00:00Z',
      problems: [],
      executions: [{ checks: [], metrics: { byOperation: {} } }],
    });
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf({ lastRuns }),
      configuration: CONFIGURATION,
    });
    answerCases({ ...CASES, outdated: true });

    expect(element.textContent).toContain('Passed, before the last change');
    expect(element.textContent).toContain('16 Dec 2026');
    expect(element.textContent).toContain('has changed since this trial');
    expect(element.textContent).not.toContain('Next: choose a benchmark');
  });

  it('names the errors of a passed trial, which do not change its verdict', () => {
    const lastRuns = [
      {
        runId: 't1',
        preset: 'trial' as const,
        requestedAt: '2026-12-16T10:00:00Z',
        verdict: 'PASS' as const,
        outdated: false,
      },
    ];
    open(lastRuns);
    show();
    http.expectOne('/api/runs/t1').flush({
      run: { runId: 't1', state: 'FINISHED', verdict: 'PASS', preset: 'trial' },
      stage: 'PUBLISH',
      workerResponds: true,
      cancellable: false,
      executionCount: 1,
    });
    http.expectOne('/api/runs/t1/result').flush({
      runId: 't1',
      verdict: 'PASS',
      startedAt: '2026-12-16T10:00:00Z',
      problems: [],
      executions: [
        {
          checks: [],
          metrics: {
            byOperation: {},
            total: {
              outcomes: {
                SUCCESS: 40,
                REJECTED: 8,
                PENDING: 0,
                CAPACITY_ERROR: 0,
                TECHNICAL_ERROR: 2,
                UNKNOWN: 1,
              },
            },
          },
        },
      ],
    });
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf({ lastRuns }),
      configuration: CONFIGURATION,
    });
    answerCases(CASES);

    expect(element.textContent).toContain('Passed, with 3 unexpected errors');
  });

  it('judges an older trial by the cases it tested, and marks it outdated although it is not the last one', () => {
    open();
    show('t0');
    http.expectOne('/api/runs/t0').flush({
      run: { runId: 't0', state: 'FINISHED', verdict: 'PASS', preset: 'trial' },
      stage: 'PUBLISH',
      workerResponds: true,
      cancellable: false,
      executionCount: 1,
    });
    http.expectOne('/api/runs/t0/result').flush({
      runId: 't0',
      verdict: 'PASS',
      startedAt: '2026-12-15T09:00:00Z',
      problems: [],
      executions: [
        {
          checks: [],
          metrics: {
            byOperation: {
              reserve: {
                submitted: 5,
                outcomes: { ...OUTCOMES, SUCCESS: 4, REJECTED: 1 },
                rejectionReasons: { ALREADY_HAS_SPACE: 1 },
              },
            },
          },
        },
      ],
    });
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf(),
      configuration: CONFIGURATION,
    });
    answerCases({
      runId: 't0',
      outdated: true,
      operations: {
        reserve: [
          { as: 'SUCCESS', reason: null },
          { as: 'REJECTED', reason: 'ALREADY_HAS_SPACE' },
        ],
      },
    });

    const reserve = element.querySelector('tbody tr')!.textContent;
    expect(reserve).toContain('✓ User or vehicle already has a reservation: 1');
    expect(reserve).not.toContain('Space already taken');
    expect(element.textContent).toContain('Passed, before the last change');
    expect(element.textContent).toContain('has changed since this trial');
  });

  it('says that unsaved changes are not part of the trial', () => {
    open();
    show('t1');
    http.expectOne('/api/runs/t1').flush({
      run: { runId: 't1', state: 'FINISHED', verdict: 'PASS', preset: 'trial' },
      stage: 'PUBLISH',
      workerResponds: true,
      cancellable: false,
      executionCount: 1,
    });
    http.expectOne('/api/runs/t1/result').flush({
      runId: 't1',
      verdict: 'PASS',
      startedAt: '2026-12-16T10:00:00Z',
      problems: [],
      executions: [{ checks: [], metrics: { byOperation: {} } }],
    });
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf(),
      configuration: CONFIGURATION,
    });
    answerCases(CASES);
    store.text.set(CONFIGURATION.replace('SPACE_TAKEN', 'ALREADY_HAS_SPACE'));
    fixture.detectChanges();

    expect(element.textContent).toContain('You have changes that are not saved');
    expect(element.querySelector('tbody tr')!.textContent).toContain('Space already taken');
  });

  describe('the approval of the target', () => {
    const waiting = summaryOf({
      target: { origin: 'https://team-x', status: 'WAITING', approvedBy: null, approvedAt: null },
    });
    const approved = summaryOf({
      target: {
        origin: 'https://team-x',
        status: 'APPROVED',
        approvedBy: 'admin@example.org',
        approvedAt: '2026-12-20T10:00:00Z',
      },
    });

    function openWaiting(): void {
      store.open('team-x').subscribe();
      http
        .expectOne('/api/applications/team-x')
        .flush({ summary: waiting, configuration: CONFIGURATION });
      http.match('/api/previews').forEach((request) => request.flush({}));
    }

    it('reads a waiting target again on entry and offers the start once it is approved', () => {
      openWaiting();
      show();
      // On entry, the target that waits is read again at once: an approval given meanwhile counts.
      http
        .expectOne('/api/applications/team-x')
        .flush({ summary: approved, configuration: CONFIGURATION });
      fixture.detectChanges();

      expect(element.textContent).not.toContain('has to approve');
      expect(button('Start the trial')!.disabled).toBe(false);
      vi.advanceTimersByTime(10_000);
      http.match('/api/worker').forEach((request) => request.flush(WORKER));
      http.expectNone('/api/applications/team-x');
    });

    it('keeps asking every 5 seconds while it waits, and shows a revocation', () => {
      store.open('team-x').subscribe();
      http
        .expectOne('/api/applications/team-x')
        .flush({ summary: approved, configuration: CONFIGURATION });
      http.match('/api/previews').forEach((request) => request.flush({}));
      show();
      http.expectNone('/api/applications/team-x');
      expect(button('Start the trial')!.disabled).toBe(false);

      // An administrator revoked it; the list on My App was read again.
      store.updateSummary(waiting);
      fixture.detectChanges();
      expect(element.textContent).toContain('An administrator has to approve https://team-x once');
      expect(element.textContent.replace(/\s+/g, ' ')).toContain(
        'before Kronos sends load to it. Kronos notices the approval by itself: this page updates without a reload.',
      );
      expect(button('Start the trial')).toBeUndefined();

      vi.advanceTimersByTime(5_000);
      http.match('/api/worker').forEach((request) => request.flush(WORKER));
      http
        .expectOne('/api/applications/team-x')
        .flush({ summary: waiting, configuration: CONFIGURATION });
      fixture.detectChanges();
      expect(button('Start the trial')).toBeUndefined();
    });

    it('tells an administrator where to approve it', () => {
      openWaiting();
      show();
      http.expectOne('/api/me').flush({ email: 'admin@example.org', admin: true, mode: 'IAP' });
      http
        .expectOne('/api/applications/team-x')
        .flush({ summary: waiting, configuration: CONFIGURATION });
      fixture.detectChanges();

      expect(element.textContent).toContain('Approve it under My App');
      expect(element.textContent).not.toContain('An administrator has to approve');
    });

    it('keeps unsaved text when the summary is read again', () => {
      openWaiting();
      store.set(['application', 'name'], 'Changed');
      show();
      http
        .expectOne('/api/applications/team-x')
        .flush({ summary: approved, configuration: CONFIGURATION });

      expect(store.textAt(['application', 'name'])).toBe('Changed');
      expect(store.dirty()).toBe(true);
      expect(store.summary()!.target.status).toBe('APPROVED');
    });
  });
});

import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { summaryOf } from '../../../../shared/testing/application-summary';
import { ConfigurationStore } from '../../services/configuration.store';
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
    expect(element.textContent).toContain('This is not an official benchmark');
    expect(element.textContent).toContain('No trial has run');
    http.expectNone({ method: 'POST', url: '/api/runs' });

    button('Start the trial')!.click();

    const request = http.expectOne({ method: 'POST', url: '/api/runs' });
    expect(request.request.body).toEqual({ applicationId: 'team-x', preset: 'trial' });
    request.flush({ run: { runId: 't1', state: 'QUEUED' } });
    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'trial'], {
      queryParams: { app: 'team-x', trial: 't1' },
    });
  });

  it('cannot start while changes are not saved', () => {
    open();
    store.set(['application', 'name'], 'Changed');
    show();

    expect(element.textContent).toContain('Save your changes first');
    expect(button('Start the trial')).toBeUndefined();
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
    fixture.detectChanges();

    const reserve = element.querySelector('tbody tr')!.textContent!;
    expect(reserve).toContain('✓ Reserved: 20');
    expect(reserve).toContain('✓ Space already taken: 7');
    expect(reserve).toContain('Fit no case: 3');
    expect(reserve).toContain('– Too much load');
    expect(element.textContent).toContain('A case that did not occur was not tested');
    expect(element.textContent).toContain('3 answers fit no case');
    const link = element.querySelector<HTMLAnchorElement>('.problems a')!;
    expect(link.getAttribute('href')).toContain('api=reserve');
    expect(link.getAttribute('href')).toContain('part=responses');
    expect(element.textContent).not.toContain('Choose an official benchmark');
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
    fixture.detectChanges();

    expect(element.textContent).toContain('Passed, before the last change');
    expect(element.textContent).toContain('16 Dec 2026');
    expect(element.textContent).toContain('has changed since this trial');
    expect(element.textContent).not.toContain('Choose an official benchmark');
  });
});

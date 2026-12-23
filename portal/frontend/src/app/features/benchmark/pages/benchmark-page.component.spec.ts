import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Confirmation } from '../../../shared/components/confirmation-dialog/confirmation-dialog.component';
import { ConfirmationService } from '../../../shared/components/confirmation-dialog/confirmation.service';
import { SETTINGS } from '../../../shared/testing/workload-settings';
import { demoAvailability } from '../../../shared/testing/demo-availability';
import { BenchmarkPageComponent } from './benchmark-page.component';

const APPLICATION = {
  id: 'team-x',
  name: 'Team X',
  baseUrl: 'http://x',
  updatedAt: '2026-12-16T10:00:00Z',
  target: { origin: 'https://x', status: 'NOT_NEEDED' },
  valid: true,
  keyNeeded: true,
  keySaved: true,
  issues: [],
  lastRuns: [] as object[],
};

const KEPT = {
  runId: 'r0',
  applicationId: 'team-x',
  baseUrl: 'http://x',
  batchIds: ['b0'],
  state: 'KEPT',
  problem: null,
  problemAt: null,
};

describe('BenchmarkPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<BenchmarkPageComponent>;
  let asked: Confirmation[];
  let answer: boolean;

  beforeEach(() => {
    vi.useFakeTimers();
    asked = [];
    answer = true;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ConfirmationService,
          useValue: {
            ask: (confirmation: Confirmation) => {
              asked.push(confirmation);
              return of(answer);
            },
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BenchmarkPageComponent);
  });

  afterEach(() => vi.useRealTimers());

  function pass(millis: number): void {
    fixture.detectChanges();
    vi.advanceTimersByTime(millis);
  }

  function progress(state: string, verdict: string | null = null) {
    const run = {
      runId: 'r1',
      state,
      verdict,
      preset: 'trial',
      requestedAt: '2026-12-16T10:00:00Z',
    };
    return { run, stage: 'SEED', workerResponds: true, cancellable: true, executionCount: 1 };
  }

  it.each([
    [{ ...APPLICATION, keySaved: false }, { available: true }, 'Enter the management key'],
    [{ ...APPLICATION, valid: false }, { available: true }, 'Correct the configuration'],
    [APPLICATION, { available: false }, 'No worker is running'],
    [APPLICATION, { available: true, activeRunId: 'other' }, 'A benchmark is running'],
    [APPLICATION, { available: true, busy: true }, 'Kronos is busy with another benchmark'],
    [
      { ...APPLICATION, target: { origin: 'https://x', status: 'WAITING' } },
      { available: true },
      'An administrator has to approve https://x once',
    ],
    [
      { ...APPLICATION, target: { origin: 'http://x', status: 'NOT_ALLOWED' } },
      { available: true },
      'only to https:// addresses',
    ],
  ])('says why a benchmark cannot start', (application, worker, reason) => {
    pass(0);
    http.expectOne('/api/applications').flush([application]);
    http.expectOne('/api/worker').flush({
      activeRunId: null,
      blockedApplications: ['team-x'],
      pendingCleanups: [KEPT],
      ...worker,
    });
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(reason);
    expect(element.textContent).toContain('Test data of an earlier benchmark');
    expect(element.querySelector<HTMLButtonElement>('[type="submit"]')!.disabled).toBe(true);
  });

  it('reads a waiting target again and allows the start once it is approved', () => {
    const waiting = { ...APPLICATION, target: { origin: 'https://x', status: 'WAITING' } };
    pass(0);
    http.expectOne('/api/applications').flush([waiting]);
    http
      .match('/api/worker')
      .forEach((request) => request.flush({ available: true, activeRunId: null }));
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('An administrator has to approve https://x once');
    expect(element.textContent).toContain(
      'Kronos notices the approval by itself: this page updates without a reload.',
    );

    pass(5_000);
    http
      .match('/api/worker')
      .forEach((request) => request.flush({ available: true, activeRunId: null }));
    http
      .expectOne('/api/applications')
      .flush([{ ...APPLICATION, target: { origin: 'https://x', status: 'APPROVED' } }]);
    fixture.detectChanges();

    expect(element.textContent).not.toContain('has to approve');
    // Approved: nothing is asked again.
    pass(10_000);
    http
      .match('/api/worker')
      .forEach((request) => request.flush({ available: true, activeRunId: null }));
    http.expectNone('/api/applications');
  });

  it('shows who runs the shared application, blocks the start, and reads again when the run has ended', () => {
    pass(0);
    http
      .expectOne('/api/applications')
      .flush([{ ...APPLICATION, managed: false, owner: 'anna@x' }]);
    http.match('/api/worker').forEach((request) =>
      request.flush({
        available: true,
        busy: true,
        activeRunId: null,
        pendingCleanups: [],
        busyWith: {
          runId: 'r9',
          applicationId: APPLICATION.id,
          applicationName: 'Team X',
          preset: 'race',
          requestedAt: '2026-12-16T10:00:00Z',
          queued: false,
          yours: false,
          startedBy: null,
          stage: 'SEED',
          executionNumber: 1,
          executionCount: 1,
        },
      }),
    );
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const headings = [...element.querySelectorAll('kronos-message .heading')].map(
      (h) => h.textContent,
    );
    expect(headings).toContain('Shared with you by anna@x as a runner');
    expect(headings).toContain('Another person is running a benchmark of this application');
    expect(element.textContent).toContain('Kronos is busy with a benchmark, see above');

    pass(2_000);
    http
      .match('/api/worker')
      .forEach((request) =>
        request.flush({ available: true, busy: false, activeRunId: null, pendingCleanups: [] }),
      );
    http
      .expectOne('/api/applications')
      .flush([{ ...APPLICATION, managed: false, owner: 'anna@x' }]);
    fixture.detectChanges();

    expect(element.textContent).not.toContain('is running a benchmark');
    expect(element.textContent).not.toContain('Kronos is busy');
  });

  it('tells a viewer that they can read the reports but start nothing', () => {
    pass(0);
    http.expectOne('/api/me').flush({ email: 'ben@x', admin: false, mode: 'IAP' });
    http
      .expectOne('/api/applications')
      .flush([{ ...APPLICATION, managed: false, role: 'VIEWER', owner: 'anna@x' }]);
    http
      .match('/api/worker')
      .forEach((request) => request.flush({ available: true, activeRunId: null }));
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    const headings = [...element.querySelectorAll('kronos-message .heading')].map(
      (h) => h.textContent,
    );
    expect(headings).toContain('Shared with you by anna@x as a viewer');
    expect(element.textContent).toContain(
      'As a viewer you can read the reports of this application, but not start runs.',
    );
  });

  it('tells an administrator to approve the target under My App', () => {
    pass(0);
    http.expectOne('/api/me').flush({ email: 'admin@example.org', admin: true, mode: 'IAP' });
    http
      .expectOne('/api/applications')
      .flush([{ ...APPLICATION, target: { origin: 'https://x', status: 'WAITING' } }]);
    http
      .match('/api/worker')
      .forEach((request) => request.flush({ available: true, activeRunId: null }));
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).toContain('Approve it under My App');
    expect(text).not.toContain('An administrator has to approve');
  });

  function startWithKeptData(confirmed: boolean): void {
    answer = confirmed;
    pass(0);
    http.expectOne('/api/applications').flush([APPLICATION]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, pendingCleanups: [] });
    (fixture.componentInstance as unknown as { start(run: object): void }).start({
      applicationId: 'team-x',
      preset: 'trial',
    });
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([KEPT]);
    fixture.detectChanges();
  }

  it('asks before it removes kept test data, then starts with exactly the confirmed batches', () => {
    startWithKeptData(true);

    expect(asked).toHaveLength(1);
    expect(asked[0].action).toBe('Clean up and start new benchmark');
    expect(asked[0].keep).toBe('Cancel');
    expect(asked[0].facts).toEqual([
      { label: 'Application ID', value: 'team-x', strong: true },
      { label: 'Base URL', value: 'http://x' },
      { label: 'Run ID', value: 'r0' },
      { label: 'Batch ID', value: 'b0' },
    ]);
    const start = http.expectOne({ method: 'POST', url: '/api/runs' });
    expect(start.request.body).toEqual({
      applicationId: 'team-x',
      preset: 'trial',
      cleanUpFirst: ['b0'],
    });
  });

  it('starts nothing and removes nothing when the user cancels', () => {
    startWithKeptData(false);

    expect(asked).toHaveLength(1);
    http.expectNone({ method: 'POST', url: '/api/runs' });
  });

  it('starts at once without a question when nothing is in the way', () => {
    pass(0);
    http.expectOne('/api/applications').flush([APPLICATION]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, pendingCleanups: [] });
    (fixture.componentInstance as unknown as { start(run: object): void }).start({
      applicationId: 'team-x',
      preset: 'trial',
    });
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([]);

    expect(asked).toHaveLength(0);
    expect(http.expectOne({ method: 'POST', url: '/api/runs' }).request.body).toEqual({
      applicationId: 'team-x',
      preset: 'trial',
    });
  });

  it('shows why an official benchmark was not started when its monitoring is not ready', () => {
    pass(0);
    http.expectOne('/api/applications').flush([APPLICATION]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, pendingCleanups: [] });
    (fixture.componentInstance as unknown as { start(run: object): void }).start({
      applicationId: 'team-x',
      preset: 'sustained',
    });
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([]);
    http.expectOne({ method: 'POST', url: '/api/runs' }).flush(
      {
        code: 'MONITORING_NOT_READY',
        message:
          'An official benchmark needs ready infrastructure monitoring of the application, so it was not started: Check the access. Trial and custom benchmarks are possible without it',
      },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent!;
    expect(text).toContain('so it was not started: Check the access');
    expect(text).toContain('Trial and custom benchmarks are possible without it');
  });

  it('keeps following a finished run while its test data is being removed', () => {
    fixture.componentRef.setInput('run', 'r1');
    pass(0);
    const cleaning = {
      ...progress('FINISHED', 'PASS'),
      pendingCleanup: { ...KEPT, runId: 'r1', state: 'CLEANING' },
    };
    http.expectOne('/api/runs/r1').flush(cleaning);
    pass(2_000);
    http.expectOne('/api/runs/r1').flush({ ...progress('FINISHED', 'PASS'), pendingCleanup: null });
    pass(10_000);

    http.expectNone('/api/runs/r1');
  });

  it('shows how to start the application of a demo, before a run and after one that sent nothing', () => {
    const command = () =>
      (fixture.nativeElement as HTMLElement).querySelector('kronos-demo-start pre')?.textContent;
    pass(0);
    http.expectOne('/api/applications').flush([{ ...APPLICATION, id: 'demo-hybrid' }]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, blockedApplications: [] });
    fixture.detectChanges();
    http.expectOne('/api/demo').flush(demoAvailability(true));
    fixture.detectChanges();
    expect(command()).toBe('start demo-hybrid');

    // The portal does not know the application of a run that never started. The address of the page does.
    fixture.componentRef.setInput('application', 'demo-hybrid');
    fixture.componentRef.setInput('run', 'r1');
    pass(0);
    const answer = progress('NOT_STARTED');
    http
      .expectOne('/api/runs/r1')
      .flush({ ...answer, run: { ...answer.run, applicationId: null } });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('No load was sent');
    expect(command()).toBe('start demo-hybrid');
  });

  it('needs no management key when the application was set up without one', () => {
    pass(0);
    http
      .expectOne('/api/applications')
      .flush([{ ...APPLICATION, keyNeeded: false, keySaved: false }]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, blockedApplications: [] });
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('No management key needed');
    expect(element.textContent).not.toContain('Enter the management key');
    expect(element.textContent).not.toContain('1 missing');
  });

  it('advises a trial, but does not require one for an official benchmark', () => {
    pass(0);
    http.expectOne('/api/applications').flush([APPLICATION]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, blockedApplications: [] });
    fixture.detectChanges();
    http.expectOne('/api/workloads').flush(SETTINGS);
    pass(300);
    http.expectOne('/api/workloads/preview').flush({
      preset: 'trial',
      category: 'TRIAL',
      official: false,
      executions: [SETTINGS.trial],
      scheduledOperations: 300,
      planned: SETTINGS.trial.planned,
    });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.textContent).toContain('Recommended first: an integration trial');
    expect(element.textContent).toContain('It is not required for an official benchmark');
    expect(element.querySelector<HTMLButtonElement>('[type="submit"]')!.disabled).toBe(false);
    expect([...element.querySelectorAll('.statements h3')].map((h) => h.textContent)).toEqual([
      'Is the setup complete?',
      'Can the requests be built?',
      'Has a trial passed?',
      'Has an official benchmark passed?',
    ]);
  });

  it('does not advise a trial when one passed with the current setup', () => {
    pass(0);
    http.expectOne('/api/applications').flush([
      {
        ...APPLICATION,
        lastRuns: [
          {
            runId: 'r1',
            preset: 'trial',
            requestedAt: '2026-12-16T10:00:00Z',
            verdict: 'PASS',
            outdated: false,
          },
        ],
      },
    ]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, blockedApplications: [] });
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain(
      'Recommended first: an integration trial',
    );
  });

  it('follows a run, survives a short interruption, and stops asking at the end', () => {
    fixture.componentRef.setInput('run', 'r1');
    pass(0);
    http.expectOne('/api/runs/r1').flush(progress('RUNNING'));
    pass(2_000);
    http.expectOne('/api/runs/r1').error(new ProgressEvent('error'));
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('does not answer');
    pass(2_000);
    http.expectOne('/api/runs/r1').flush(progress('FINISHED', 'PASS'));
    pass(10_000);

    http.expectNone('/api/runs/r1');
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).not.toContain('does not answer');
    expect(text).toContain('Open report');
  });
});

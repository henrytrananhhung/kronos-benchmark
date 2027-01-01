import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Confirmation } from '~/shared/components/confirmation-dialog/confirmation-dialog.component';
import { SETTINGS } from '~/shared/testing/workload-settings';
import { demoAvailability } from '~/shared/testing/demo-availability';
import {
  AccessCheck,
  ConditionKind,
  Preset,
  StartCondition,
  StartReadiness,
} from '~/shared/models/run.model';
import { provideConfirmation } from '~/shared/testing/confirmation';
import { RunDraft } from '../services/run-draft';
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

const READY: StartReadiness = {
  ready: true,
  conditions: [
    { kind: 'CONFIGURATION', title: 'Configuration', state: 'READY', details: [], who: null },
  ],
  accessCheck: null,
};

function open(
  kind: ConditionKind,
  title: string,
  details: string[],
  changes: Partial<StartCondition> = {},
): StartCondition {
  return { kind, title, state: 'MISSING', details, who: 'YOU', ...changes };
}

const SQL = open('CLOUD_SQL', 'Cloud SQL monitoring', ['Name at least one Cloud SQL instance']);
const CHECK = open('ACCESS_CHECK', 'Access check', ['Check the access']);
const REDIS = open('REDIS', 'Redis monitoring', ['Kronos has no permission to read the cache'], {
  state: 'WARNING',
});
const notReady = (...conditions: StartCondition[]): StartReadiness => ({
  ready: false,
  conditions: [...READY.conditions, ...conditions],
  accessCheck: null,
});

const access = (changes: Partial<AccessCheck> = {}): AccessCheck => ({
  needed: false,
  checkedAt: '2026-12-16T10:00:00Z',
  validForSeconds: 3_600,
  ...changes,
});
/** The access was checked long ago. The owner would have to check it, but the backend can do it now. */
const EXPIRED: StartReadiness = {
  ...notReady({ ...CHECK, state: 'INVALID', who: 'OWNER', details: ['The check is too old'] }),
  accessCheck: access({ needed: true, validForSeconds: 0 }),
};
const CHECKING: StartReadiness = {
  ...notReady({
    ...CHECK,
    state: 'WAITING',
    who: null,
    details: ['Kronos is checking the access'],
  }),
  accessCheck: access({ checkedAt: null, validForSeconds: 0 }),
};
const CHECKED: StartReadiness = { ...READY, accessCheck: access() };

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
        provideConfirmation(() => answer, asked),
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

  /** Answers every open question whether a benchmark can start. Returns how many there were. */
  function ready(answer: StartReadiness = READY): number {
    const questions = http
      .match(({ method, url }) => method === 'GET' && url === '/api/runs/readiness')
      .filter(({ cancelled }) => !cancelled);
    questions.forEach((question) => question.flush(answer));
    fixture.detectChanges();
    return questions.length;
  }

  /** Answers every request for a new check of the access. Returns how many there were. */
  function checks(answer: StartReadiness): number {
    const requests = http
      .match(({ method, url }) => method === 'POST' && url === '/api/runs/readiness')
      .filter(({ cancelled }) => !cancelled);
    requests.forEach((request) => request.flush(answer));
    fixture.detectChanges();
    return requests.length;
  }

  const page = () => fixture.nativeElement as HTMLElement;
  const bar = () => page().querySelector('kronos-start-bar')!.textContent.replace(/\s+/g, ' ');

  /** Shows the application, and what the backend says about a start. */
  function show(
    answer: StartReadiness,
    preset: Preset = 'trial',
    application: object = APPLICATION,
  ): void {
    TestBed.inject(RunDraft).preset.set(preset);
    pass(0);
    http.expectOne('/api/applications').flush([application]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, pendingCleanups: [] });
    fixture.detectChanges();
    http.expectOne('/api/workloads').flush(SETTINGS);
    pass(0);
    http.expectOne('/api/workloads/preview').flush({
      preset,
      category: 'OFFICIAL',
      official: true,
      executions: [SETTINGS.trial],
      scheduledOperations: 300,
      planned: SETTINGS.trial.planned,
    });
    pass(0);
    ready(answer);
  }

  function click(label: string): void {
    [...document.querySelectorAll<HTMLElement>('button, a')]
      .find(
        (control) =>
          control.getAttribute('aria-label') === label || control.textContent.trim() === label,
      )!
      .click();
    fixture.detectChanges();
  }

  const dialog = () =>
    document.querySelector('mat-dialog-container')?.textContent.replace(/\s+/g, ' ') ?? null;

  /** Dialogs close with an animation. */
  async function closed(): Promise<void> {
    await vi.advanceTimersByTimeAsync(500);
    fixture.detectChanges();
  }

  it('allows the start when the backend says so, and names warnings that stop nothing', () => {
    show({ ...READY, conditions: [...READY.conditions, REDIS] }, 'sustained');

    expect(submit(page())!.disabled).toBe(false);
    expect(bar()).toContain('Ready to start');
    expect(bar()).toContain('1 warning: Redis monitoring');
  });

  it('says beside the start what stops it, and explains all of it at once', () => {
    show(notReady(SQL, CHECK, REDIS), 'sustained');

    expect(submit(page())!.disabled).toBe(true);
    expect(bar()).toContain('Not ready: 2 open points');
    expect(bar()).toContain('Cloud SQL monitoring · Access check');
    click('Show what is missing');
    expect(dialog()).toContain('This benchmark cannot start yet');
    expect(dialog()).toContain('To do before it can start (2)');
    expect(dialog()).toContain('Name at least one Cloud SQL instance');
    expect(dialog()).toContain('Warnings, they do not stop the start (1)');
    expect(dialog()).toContain('possible without the monitoring');
  });

  it('gives the sentence itself when only one thing stops the start', () => {
    show(notReady(open('KEY', 'Management key', ['Enter the management key under My App first'])));
    expect(bar()).toContain('Not ready: 1 open point');
    expect(bar()).toContain('Enter the management key under My App first');
  });

  it('asks for each workload anew, and allows nothing with the answer for another one', () => {
    show(READY);
    TestBed.inject(RunDraft).preset.set('race');
    pass(0);
    fixture.detectChanges();
    expect(submit(page())!.disabled).toBe(true);
    const question = http.expectOne(({ url }) => url === '/api/runs/readiness');
    expect(question.request.params.get('preset')).toBe('race');
    expect(question.request.params.get('applicationId')).toBe('team-x');
  });

  it('asks again by itself only while something stops the start', () => {
    show(notReady(CHECK));
    pass(10_000);
    expect(ready()).toBe(1);
    pass(30_000);
    expect(ready()).toBe(0);
  });

  it('has an expired access check renewed by itself, and shows one thing to wait for', () => {
    show(EXPIRED, 'race');
    expect(bar()).not.toContain('too old');
    expect(checks(CHECKING)).toBe(1);
    expect(bar()).toContain('Not ready yet');
    expect(bar()).toContain('Kronos is checking the access');

    pass(10_000);
    expect(ready(CHECKED)).toBe(1);
    expect(checks(CHECKING)).toBe(0);
    expect(bar()).toContain('Ready to start');
  });

  it('says why when the check cannot be asked for, and tries again only with its next question', () => {
    show(EXPIRED, 'race');
    http
      .expectOne({ method: 'POST', url: '/api/runs/readiness?applicationId=team-x&preset=race' })
      .flush(null, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(bar()).toContain('The check is too old');
    expect(checks(CHECKING)).toBe(0);
  });

  it('never repeats a failed access check by itself, but does when somebody asks for it', () => {
    const failed = {
      ...notReady({ ...SQL, state: 'INVALID', who: 'OWNER', details: ['No permission'] }),
      accessCheck: access(),
    } as StartReadiness;
    show(failed, 'race');
    for (let minute = 0; minute < 5; minute++) {
      pass(60_000);
      ready(failed);
    }
    expect(checks(CHECKING)).toBe(0);

    click('Show what is missing');
    expect(dialog()).toContain('No permission');
    expect(dialog()).toContain('The owner of the application can correct it.');
    expect(dialog()).toMatch(/last checked at \d\d:\d\d:\d\d/);
    click('Check again');
    expect(checks(CHECKING)).toBe(1);
    expect(dialog()).toContain('Waiting for (1)');
    expect(dialog()).toContain('You do not have to do anything');
    expect(dialog()).not.toContain('No permission');
  });

  it('shows the same in the open window as on the page, without a click', () => {
    show(EXPIRED, 'race');
    checks(CHECKING);
    click('Show what is missing');
    expect(dialog()).toContain('This benchmark cannot start yet');
    expect(ready()).toBe(0);

    pass(10_000);
    ready(CHECKED);
    expect(bar()).toContain('Ready to start');
    expect(dialog()).toContain('This benchmark can start');
  });

  it('still names what somebody has to correct while the access is checked', () => {
    const confirm = open('CONFIRMATION', 'Confirmation of the resources', ['Confirm it'], {
      who: 'OWNER',
    });
    show({ ...CHECKING, conditions: [...CHECKING.conditions, confirm] }, 'race');
    expect(bar()).toContain('Not ready: 2 open points');
    click('Show what is missing');
    expect(dialog()).toContain('To do before it can start (2)');
    expect(dialog()).toContain('Confirm it');
  });

  it('asks once more when the access check behind “ready” expires, and not while the page is hidden', () => {
    show(CHECKED, 'race');
    pass(3_590_000);
    expect(ready()).toBe(0);

    const hidden = vi.spyOn(document, 'hidden', 'get').mockReturnValue(true);
    pass(600_000);
    expect(ready()).toBe(0);
    hidden.mockRestore();
    pass(10_000);
    expect(ready(EXPIRED)).toBe(1);
    expect(checks(CHECKING)).toBe(1);
    pass(10_000);
    ready(CHECKED);
    expect(bar()).toContain('Ready to start');
    pass(3_000_000);
    expect(ready()).toBe(0);
  });

  it('renews an expired check at the start, explains it, and starts nothing', () => {
    show(CHECKED, 'race');
    submit(page())!.click();
    fixture.detectChanges();
    expect(ready(EXPIRED)).toBe(1);
    expect(checks(CHECKING)).toBe(1);
    http.expectNone({ method: 'POST', url: '/api/runs' });
    expect(dialog()).toContain('Kronos is checking the access');
  });

  it('shows what the owner has corrected in the setup meanwhile, without a reload', () => {
    const withoutKey = notReady(open('KEY', 'Management key', ['Enter the key'], { who: 'OWNER' }));
    show(withoutKey, 'trial', { ...APPLICATION, keySaved: false });
    expect(page().textContent).toContain('Management key missing');
    pass(10_000);
    ready(withoutKey);
    http.expectNone('/api/applications');

    pass(10_000);
    const key = open('KEY', 'Management key', [], { state: 'READY', who: null });
    ready({ ...READY, conditions: [...READY.conditions, key] });
    http.expectOne('/api/applications').flush([APPLICATION]);
    fixture.detectChanges();
    expect(page().textContent).toContain('Management key saved');
    expect(page().textContent).not.toContain('Management key missing');
  });

  it('says that it could not check when the backend does not answer', () => {
    show(READY);
    TestBed.inject(RunDraft).preset.set('race');
    pass(0);
    http
      .expectOne(({ url }) => url === '/api/runs/readiness')
      .flush({ message: 'Something failed' }, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(bar()).toContain('could not check whether this benchmark can start');
    expect(submit(page())!.disabled).toBe(true);
  });

  it('checks again at the start, and explains instead of starting when something has changed', () => {
    show(READY);
    submit(page())!.click();
    fixture.detectChanges();
    expect(ready(notReady(CHECK))).toBe(1);

    http.expectNone({ method: 'POST', url: '/api/runs' });
    http.expectNone('/api/runs/in-the-way?applicationId=team-x');
    expect(dialog()).toContain('Check the access');
  });

  it('opens the monitoring from the list, and shows afterwards what is still open', async () => {
    show(notReady(SQL, CHECK), 'race');
    click('Show what is missing');
    click('Open monitoring: Cloud SQL monitoring');
    await closed();
    http.expectOne('/api/applications/team-x/monitoring').error(new ProgressEvent('error'));
    fixture.detectChanges();
    expect(dialog()).toContain('Infrastructure monitoring for “Team X”');

    click('Close');
    await closed();
    ready(notReady(CHECK));
    expect(dialog()).toContain('To do before it can start (1)');
    expect(dialog()).not.toContain('Cloud SQL');
  });

  it('keeps the application, the workload and the settings when somebody comes back', () => {
    show(READY, 'custom');
    const users = () => page().querySelector<HTMLInputElement>('input[formControlName="users"]')!;
    users().value = '77';
    users().dispatchEvent(new Event('input'));
    fixture.detectChanges();
    fixture.destroy();

    fixture = TestBed.createComponent(BenchmarkPageComponent);
    pass(100);
    http.match('/api/applications').forEach((request) => request.flush([APPLICATION]));
    fixture.detectChanges();
    http.match('/api/workloads').forEach((request) => request.flush(SETTINGS));
    fixture.detectChanges();
    expect(users().value).toBe('77');
  });

  it.each([
    [APPLICATION, { available: false }, 'No worker is running'],
    [APPLICATION, { available: true, activeRunId: 'other' }, 'A benchmark is running'],
    [APPLICATION, { available: true, busy: true }, 'Kronos is busy with another benchmark'],
    [
      { ...APPLICATION, target: { origin: 'https://x', status: 'WAITING' } },
      { available: true },
      'An administrator has to approve https://x once',
    ],
  ])('shows what is going on at the top of the page', (application, worker, notice) => {
    pass(0);
    http.expectOne('/api/applications').flush([application]);
    http.expectOne('/api/worker').flush({
      activeRunId: null,
      blockedApplications: ['team-x'],
      pendingCleanups: [KEPT],
      ...worker,
    });
    pass(0);
    ready(notReady(CHECK));

    expect(page().textContent).toContain(notice);
    expect(page().textContent).toContain('Test data of an earlier benchmark');
    expect(submit(page())!.disabled).toBe(true);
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
    expect(element.textContent).toContain('You cannot start runs.');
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
    expect(ready()).toBeGreaterThan(0);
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

  /** Leaves the page after its first answers and opens it again, up to the plan of the trial. */
  function visitAgain(): HTMLElement {
    const planned = () => {
      vi.advanceTimersByTime(0);
      http.expectOne('/api/workloads/preview').flush({
        preset: 'trial',
        category: 'TRIAL',
        official: false,
        executions: [SETTINGS.trial],
        scheduledOperations: 300,
        planned: SETTINGS.trial.planned,
      });
      fixture.detectChanges();
    };
    pass(0);
    http.expectOne('/api/applications').flush([APPLICATION]);
    http
      .expectOne('/api/worker')
      .flush({ available: true, activeRunId: null, pendingCleanups: [KEPT] });
    fixture.detectChanges();
    http.expectOne('/api/workloads').flush(SETTINGS);
    fixture.detectChanges();
    planned();
    fixture.destroy();

    fixture = TestBed.createComponent(BenchmarkPageComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    // The heading comes first, because the form takes a moment to draw.
    expect(element.querySelector('h1')?.textContent).toBe('Run Benchmark');
    expect(element.querySelector('kronos-run-form')).toBeNull();
    vi.advanceTimersToNextFrame();
    fixture.detectChanges();
    expect(element.querySelector('kronos-run-form')).not.toBeNull();
    expect(element.textContent).toContain('Test data of an earlier benchmark');
    planned();
    return element;
  }

  const submit = (element: HTMLElement) =>
    element.querySelector<HTMLButtonElement>('[type="submit"]');

  it('shows what it knew when it is opened again, but starts nothing before it has asked', () => {
    const element = visitAgain();
    ready();
    expect(submit(element)!.disabled).toBe(true);

    http.expectOne('/api/applications').flush([APPLICATION]);
    fixture.detectChanges();
    ready();

    expect(submit(element)!.disabled).toBe(false);
  });

  it('starts nothing when the application was changed since the last visit', () => {
    const element = visitAgain();
    ready();
    http.expectOne('/api/applications').flush([{ ...APPLICATION, role: 'VIEWER' }]);
    pass(0);
    const refused = open('ROLE', 'Your role', ['As a viewer you cannot start runs'], {
      state: 'INVALID',
      who: 'OWNER',
    });
    expect(ready(notReady(refused))).toBe(1);

    expect(submit(element)!.disabled).toBe(true);
    expect(bar()).toContain('As a viewer you cannot start runs');
  });

  it('shows only the problem when the applications may not be read any more', () => {
    const element = visitAgain();
    http
      .expectOne('/api/applications')
      .flush(
        { code: 'NOT_REGISTERED', message: 'anna@x is not registered for Kronos', issues: [] },
        { status: 403, statusText: 'Forbidden' },
      );
    fixture.detectChanges();

    expect(submit(element)).toBeNull();
    expect(element.textContent).toContain('anna@x is not registered for Kronos');
  });

  it('shows a new run at once with the answer to its start, and asks for its state as before', () => {
    const element = fixture.nativeElement as HTMLElement;
    const shown = () => element.querySelector('kronos-run-progress');
    const go = (run: string | undefined) => {
      fixture.componentRef.setInput('run', run);
      fixture.detectChanges();
    };
    pass(0);
    http.expectOne('/api/applications').flush([APPLICATION]);
    (fixture.componentInstance as unknown as { start(run: object): void }).start({
      applicationId: 'team-x',
      preset: 'trial',
    });
    expect(ready()).toBeGreaterThan(0);
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([]);
    http.expectOne({ method: 'POST', url: '/api/runs' }).flush(progress('QUEUED'));

    go('r1');
    expect(shown()).not.toBeNull();
    vi.advanceTimersByTime(0);
    http.expectOne('/api/runs/r1').flush(progress('FINISHED', 'PASS'));
    fixture.detectChanges();
    expect(shown()!.textContent).toContain('Open report');

    // The answer to the start is old now: whoever comes back waits for the state of the run.
    go(undefined);
    go('r1');
    expect(shown()).toBeNull();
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
    expect(ready()).toBeGreaterThan(0);
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([]);

    expect(asked).toHaveLength(0);
    expect(http.expectOne({ method: 'POST', url: '/api/runs' }).request.body).toEqual({
      applicationId: 'team-x',
      preset: 'trial',
    });
  });

  it('explains a refusal where the person is, with everything that is open', () => {
    show(READY, 'sustained');
    submit(page())!.click();
    fixture.detectChanges();
    ready();
    http.expectOne('/api/runs/in-the-way?applicationId=team-x').flush([]);
    http.expectOne({ method: 'POST', url: '/api/runs' }).flush(
      {
        code: 'MONITORING_NOT_READY',
        message: 'It was not started: Check the access',
        issues: [],
      },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    ready(notReady(CHECK));

    expect(dialog()).toContain('The benchmark was not started');
    expect(dialog()).toContain('It was not started: Check the access');
    expect(dialog()).toContain('To do before it can start (1)');
    // Said once: not at the top of the page as well.
    expect(page().querySelector('kronos-problem')).toBeNull();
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

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('No load was sent');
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
    ready();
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

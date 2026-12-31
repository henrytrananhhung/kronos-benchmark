import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { ApplicationSummary } from '~/shared/models/application.model';
import { ValidationIssue } from '~/shared/models/validation-issue.model';
import { demoAvailability } from '~/shared/testing/demo-availability';
import { summaryOf } from '~/shared/testing/application-summary';
import { provideConfirmation } from '~/shared/testing/confirmation';
import { ConfigurationStore } from '../services/configuration.store';
import { StartPageComponent } from './start-page.component';

const APIS_MISSING: ValidationIssue = {
  severity: 'ERROR',
  location: '',
  message: 'Missing',
  hint: null,
  missing: '/operations',
};
const RUN = { runId: 'r', requestedAt: '2026-12-16T10:00:00Z', verdict: 'PASS' } as const;

describe('StartPageComponent', () => {
  let http: HttpTestingController;
  let store: ConfigurationStore;
  let fixture: ComponentFixture<StartPageComponent>;
  let element: HTMLElement;
  let navigate: ReturnType<typeof vi.spyOn>;
  let confirmed: boolean;

  beforeEach(() => {
    confirmed = true;
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        provideConfirmation(() => confirmed),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(ConfigurationStore);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  function signIn(admin: boolean): void {
    http.expectOne('/api/me').flush({ email: admin ? 'admin@x' : 'anna@x', admin, mode: 'IAP' });
    fixture.detectChanges();
  }

  const WAITING = {
    origin: 'https://team-x',
    status: 'WAITING',
    approvedBy: null,
    approvedAt: null,
  } as const;

  function show(saved: ApplicationSummary[], available = false): void {
    fixture = TestBed.createComponent(StartPageComponent);
    element = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/applications').flush(saved);
    http.match('/api/demo').forEach((question) => question.flush(demoAvailability(available)));
    fixture.detectChanges();
  }

  /** Opens "Manage" of Team X, chooses there, and waits until that dialog is closed. */
  async function manage(choice?: string): Promise<void> {
    click('Manage Team X');
    if (choice) {
      click(choice);
      await vi.waitFor(() => expect(document.querySelector('mat-dialog-container')).toBeNull());
      fixture.detectChanges();
    }
  }

  function click(label: string): void {
    const controls = [...document.querySelectorAll<HTMLElement>('button, a')];
    controls
      .find(
        (control) =>
          control.getAttribute('aria-label') === label || control.textContent.trim() === label,
      )!
      .click();
    fixture.detectChanges();
  }

  function choose(label: string): void {
    [...element.querySelectorAll('mat-radio-button')]
      .find((option) => option.textContent.trim() === label)!
      .querySelector('input')!
      .click();
    fixture.detectChanges();
  }

  it('shows the running benchmark and the kept test data of each application', async () => {
    show([summaryOf({}), summaryOf({ id: 'team-y', name: 'Team Y', baseUrl: 'http://team-y' })]);
    await new Promise((resolve) => setTimeout(resolve, 0));
    http.expectOne('/api/worker').flush({
      available: false,
      busy: true,
      activeRunId: 'r2',
      busyWith: {
        runId: 'r2',
        applicationId: 'team-y',
        applicationName: 'Team Y',
        preset: 'sustained',
        requestedAt: '2026-12-16T10:00:00Z',
        queued: false,
        yours: false,
        startedBy: 'ben@example.com',
        stage: 'EXECUTE',
        executionNumber: 2,
        executionCount: 3,
      },
      blockedApplications: [],
      seenAt: null,
      pendingCleanups: [
        {
          runId: 'r1',
          applicationId: 'team-x',
          baseUrl: 'http://team-x',
          batchIds: ['b1'],
          state: 'KEPT',
          problem: null,
          problemAt: null,
        },
      ],
    });
    http.expectNone('/api/runs/r2');
    fixture.detectChanges();

    const banner = element.querySelector('kronos-busy-notice kronos-message')!;
    expect(banner.querySelector('.heading')!.textContent).toBe(
      'ben@example.com is running a benchmark of Team Y',
    );
    expect(banner.textContent).toContain('team-y');
    expect(banner.textContent).toContain('Worker not responding');
    expect(banner.textContent).toContain('Stage: Load');
    expect(banner.textContent).toContain('Execution 2 of 3');
    expect(banner.textContent).toContain('starting a trial or a benchmark is disabled');
    expect(banner.querySelector('a')!.getAttribute('href')).toBe('/run?run=r2');
    const busyRow = element.querySelectorAll('tbody tr')[1];
    expect(busyRow.textContent).toContain('Benchmark by ben@example.com is running now');
    const row = element.querySelector('tbody tr')!;
    expect(row.querySelector('kronos-app-identity strong')!.textContent).toBe('team-x');
    expect(row.textContent).toContain('Test data kept');
    expect(row.textContent).toContain('Test data of run r1');
  });

  it('lets an administrator approve exactly the shown target, and nobody else', () => {
    show([summaryOf({ owner: 'anna@x', target: WAITING })]);
    signIn(true);
    expect(element.textContent).toContain('Owner: anna@x');

    click('Approve the target of Team X');

    const request = http.expectOne({
      method: 'PUT',
      url: '/api/applications/team-x/target-approval',
    });
    expect(request.request.body).toEqual({ origin: 'https://team-x' });
    request.flush({ summary: summaryOf(), configuration: '{}' });
    http.expectOne('/api/applications').flush([summaryOf()]);
    fixture.destroy();

    show([summaryOf({ owner: 'anna@x', target: WAITING })]);
    http.match('/api/me').forEach((question) => question.flush(null));
    expect(element.textContent).toContain('Target waits for approval by an administrator');
  });

  it('tells a participant that the target waits, without an action', () => {
    show([summaryOf({ owner: 'anna@x', target: WAITING })]);
    signIn(false);

    expect(element.textContent).toContain('Target waits for approval by an administrator');
    expect(element.textContent).not.toContain('Approve target');
    expect(element.textContent).not.toContain('Owner:');
  });

  it('shows an application shared with this person to run it, without setup or "Manage"', () => {
    show([summaryOf({ owner: 'anna@x', managed: false, role: 'RUNNER', sharing: null })]);
    signIn(false);

    expect(element.querySelector('h2#saved')!.textContent).toContain('those shared with you');
    expect(element.textContent.replace(/\s+/g, ' ')).toContain(
      'Shared with you by anna@x as a runner: you can run it and read all its reports, not change it',
    );
    const run = element.querySelector<HTMLAnchorElement>(
      'a[aria-label="Run a trial or a benchmark with Team X"]',
    );
    expect(run!.getAttribute('href')).toBe('/run?application=team-x');
    expect(element.querySelector('[aria-label="Manage Team X"]')).toBeNull();
    expect(element.querySelector('[aria-label="Open Team X"]')).toBeNull();
    expect(element.querySelector('[aria-label="Continue with Team X"]')).toBeNull();
  });

  it('lets a viewer open an application shared with them, without running it', () => {
    show([summaryOf({ owner: 'anna@x', managed: false, role: 'VIEWER', sharing: null })]);
    signIn(false);

    expect(element.textContent.replace(/\s+/g, ' ')).toContain(
      'Shared with you by anna@x as a viewer: you can read it and all its reports, not run or change it',
    );
    const open = element.querySelector<HTMLAnchorElement>('a[aria-label="Open Team X"]');
    expect(open!.getAttribute('href')).toBe('/run?application=team-x');
    expect(open!.textContent.trim()).toBe('Open');
    expect(
      element.querySelector('a[aria-label="Run a trial or a benchmark with Team X"]'),
    ).toBeNull();
  });

  it('offers monitoring only where Kronos can read from Google Cloud', async () => {
    show([summaryOf({ monitoring: null })]);
    await manage();
    expect(document.body.textContent).toContain('Manage “Team X”');
    expect(document.body.textContent).not.toContain('Infrastructure monitoring');
  });

  it('asks an administrator to review the monitoring that waits for approval', () => {
    show([summaryOf({ monitoring: 'WAITING' })]);
    expect(element.textContent).toContain('Monitoring waits for approval by an administrator');
    expect(element.textContent).not.toContain('Review monitoring');

    signIn(true);
    click('Review the monitoring of Team X');
    http.expectOne('/api/applications/team-x/monitoring');
    expect(document.body.textContent).toContain('Infrastructure monitoring for “Team X”');
  });

  it('tells the owner with how many people the application is shared, and offers to share it', async () => {
    const shared = summaryOf({
      sharing: {
        grants: [
          { email: 'ben@x', role: 'RUNNER', grantedAt: '2026-12-20T10:00:00Z', grantedBy: null },
          { email: 'carl@x', role: 'VIEWER', grantedAt: '2026-12-20T10:00:00Z', grantedBy: 'x' },
        ],
        everyone: { role: 'VIEWER', grantedAt: '2026-12-20T10:00:00Z', grantedBy: 'anna@x' },
        excluded: [],
      },
    });
    show([shared]);
    signIn(false);
    expect(element.textContent).toContain('Shared with 2 people and all participants');
    await manage();
    expect(document.body.textContent).toContain('Share …');
  });

  it('offers no sharing on a computer without login', async () => {
    show([summaryOf()]);
    http.expectOne('/api/me').flush({ email: 'local', admin: true, mode: 'LOCAL' });
    fixture.detectChanges();
    await manage();
    expect(document.body.textContent).toContain('Duplicate');
    expect(document.body.textContent).not.toContain('Share …');
  });

  it('says only that Kronos is busy when the benchmark belongs to somebody else', async () => {
    show([]);
    await new Promise((resolve) => setTimeout(resolve, 0));
    http.expectOne('/api/worker').flush({
      available: true,
      busy: true,
      activeRunId: null,
      blockedApplications: [],
      seenAt: null,
      pendingCleanups: [],
    });
    fixture.detectChanges();

    expect(element.textContent).toContain('Kronos is busy with another benchmark');
    expect(element.querySelector('.active')).toBeNull();
  });

  it('says separately what is known about setup, trial and official benchmark', () => {
    show([summaryOf({ lastRuns: [{ ...RUN, preset: 'trial', outdated: true }] })]);

    const row = element.querySelector('tbody tr')!.textContent;
    expect(row).toContain('Complete');
    expect(row).toContain('Passed, before the last change');
    expect(row).toContain('Not run');
    expect(row).not.toMatch(/ready/i);
    expect(element.querySelector('[aria-label="Run a trial with Team X"]')).not.toBeNull();
  });

  it('continues an unfinished setup at its first open step', () => {
    show([summaryOf({ valid: false, issues: [APIS_MISSING] })]);
    expect(element.querySelector('tbody')!.textContent).toContain('2 of 3 steps complete');

    click('Continue with Team X');

    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'apis'], {
      queryParams: { app: 'team-x' },
    });
  });

  it('imports a file exactly as it is and saves nothing', async () => {
    const text = '{\n  "application": {"id":"x","unknown":1.50}\n}\n';
    show([]);
    expect(element.textContent).toContain(
      'Open a Kronos configuration file, exported from Kronos or written by the Kronos plugin for Claude Code.',
    );
    const field = element.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(field, 'files', { value: [new File([text], 'x.json')] });

    field.dispatchEvent(new Event('change'));
    await vi.waitFor(() => expect(store.text()).toBe(text));

    expect(store.dirty()).toBe(true);
    http.expectNone(({ method }) => method !== 'GET');
  });

  it('without the demo of the portal, opens the saved example or the published one', () => {
    show([summaryOf({ id: 'mock-standard' })]);
    expect(element.querySelector('mat-radio-group')).toBeNull();
    click('Open the demo');
    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'connection'], {
      queryParams: { app: 'mock-standard' },
    });
    fixture.destroy();

    show([]);
    click('Open the demo');
    http
      .expectOne('/api/examples')
      .flush([{ id: 'standard-seed', name: '', configuration: '{"demo":1}', seedResponse: '' }]);
    expect(store.text()).toBe('{"demo":1}');
  });

  it.each([
    ['Synchronous', 'SYNCHRONOUS', 'demo'],
    ['Asynchronous', 'ASYNCHRONOUS', 'demo-async'],
    ['Hybrid', 'HYBRID', 'demo-hybrid'],
  ])('lets the portal create the %s demo with its key, and opens it', (label, mode, id) => {
    show([], true);
    choose(label);
    click('Open the demo');
    const created = http.expectOne({ method: 'POST', url: `/api/demo?mode=${mode}` });
    expect(created.request.body).toBeNull();
    created.flush({ summary: summaryOf({ id }), configuration: '{}' });

    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'review'], {
      queryParams: { app: id },
    });
    http.expectNone('/api/runs');
  });

  it('shows how to start the application of a demo only when it does not run by itself', () => {
    show([], true);
    expect(element.querySelector('pre')).toBeNull();

    choose('Asynchronous');
    expect(element.querySelector('pre')!.textContent).toBe('start demo-async');
    expect(element.textContent).toContain('Reservations and deposits are accepted first');

    choose('Synchronous');
    expect(element.querySelector('pre')).toBeNull();
    http.expectNone(({ method }) => method !== 'GET');
  });

  it('asks before unsaved work is lost', () => {
    confirmed = false;
    store.start('{"application":{"name":"Half done"}}');
    show([summaryOf()]);
    expect(element.textContent).toContain('Half done');

    click('Open Team X');

    expect(store.textAt(['application', 'name'])).toBe('Half done');
    expect(navigate).not.toHaveBeenCalled();
  });

  it('duplicates with a new ID and without saving', async () => {
    show([summaryOf(), summaryOf({ id: 'team-x-copy' })]);
    await manage('Duplicate');
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf(),
      configuration: '{"application":{"id":"team-x","name":"Team X"},"unknown":[1]}',
    });

    expect(JSON.parse(store.text())).toEqual({
      application: { id: 'team-x-copy2', name: 'Team X (copy)' },
      unknown: [1],
    });
    expect(store.summary()).toBeNull();
    http.expectNone(({ method }) => method !== 'GET');
  });

  it('does not duplicate a number that the browser would change', async () => {
    show([summaryOf()]);
    await manage('Duplicate');
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf(),
      configuration: '{"application":{"id":"team-x"},"n":12345678901234567890}',
    });
    fixture.detectChanges();

    expect(store.opened()).toBe(false);
    expect(element.textContent).toContain('would round');
  });

  it.each([true, false])('deletes only after a confirmation (%s)', async (answer) => {
    confirmed = answer;
    show([summaryOf()]);
    await manage('Delete …');

    if (answer) {
      http.expectOne({ method: 'DELETE', url: '/api/applications/team-x' }).flush(null);
      http.expectOne('/api/applications').flush([]);
    } else {
      http.expectNone(({ method }) => method === 'DELETE');
    }
  });
});

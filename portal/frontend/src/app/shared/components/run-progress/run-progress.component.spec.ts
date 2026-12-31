import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RunProgress } from '~/shared/models/run.model';
import { duration, RunProgressComponent } from './run-progress.component';

const RUNNING: RunProgress = {
  run: {
    runId: '20261216-101500-a1b2c3',
    applicationId: 'team-x',
    applicationName: 'Team X',
    baseUrl: 'http://team-x:8080',
    preset: 'full',
    category: 'OFFICIAL',
    requestedAt: '2026-12-16T10:15:00Z',
    state: 'RUNNING',
    verdict: null,
    official: true,
    size: null,
    shape: null,
    cleanup: null,
    owner: 'local',
    visibility: 'PRIVATE',
    managed: true,
  },
  stage: 'EXECUTE',
  executionId: 'sustained-1',
  executionNumber: 2,
  executionCount: 3,
  updatedAt: '2026-12-16T10:16:00Z',
  workerResponds: true,
  cancelRequested: false,
  cancellable: true,
  detail: null,
  liveness: 'RUNNING',
  workerSeenAt: '2026-12-16T10:16:55Z',
  plannedLoadSeconds: 200,
  plannedLoadTotal: 400,
  plannedLoadEndAt: '2026-12-16T10:19:20Z',
  settlementSeconds: 120,
  pendingCleanup: null,
};

const FINISHED: RunProgress = {
  ...RUNNING,
  run: { ...RUNNING.run, state: 'FINISHED', verdict: 'PASS', cleanup: 'KEPT' },
  stage: 'PUBLISH',
  liveness: null,
  plannedLoadEndAt: null,
  pendingCleanup: {
    runId: '20261216-101500-a1b2c3',
    applicationId: 'team-x',
    baseUrl: 'http://team-x:8080',
    batchIds: ['20261216-101500-a1b2c3-sustained-2'],
    state: 'KEPT',
    problem: null,
    problemAt: null,
  },
};

describe('RunProgressComponent', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-16T10:17:00Z'));
  });

  afterEach(() => vi.useRealTimers());

  function show(progress: RunProgress) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(RunProgressComponent);
    fixture.componentRef.setInput('progress', progress);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return { element, text: element.textContent ?? '' };
  }

  it('names the application by its ID in bold, with the address and the run ID', () => {
    const { element, text } = show(RUNNING);

    expect(element.querySelector('kronos-app-identity strong')?.textContent).toBe('team-x');
    expect(text).toContain('http://team-x:8080');
    expect(text).toContain('Run ID');
    expect(text).toContain('20261216-101500-a1b2c3');
  });

  it('marks the current stage and the execution', () => {
    const { element, text } = show(RUNNING);

    expect(element.querySelector('[aria-current="step"]')?.textContent).toContain('Load');
    expect(element.querySelectorAll('.done')).toHaveLength(3);
    expect(text).toContain('Execution 2 of 3');
    expect(text).toContain('Cancel benchmark');
  });

  it('shows the planned load time that is left, and how long the stage and the run have taken', () => {
    const { element, text } = show(RUNNING);

    expect(text).toContain('about 2 min 20 s left of 3 min 20 s planned');
    expect(text).toContain('Current stage for 1 min 00 s');
    expect(text).toContain('2 min 00 s ago');
    expect(text).toContain('up to 120 s');
    expect(text).toContain('Last sign of life of the worker: 5 s ago');
    expect(element.querySelector('mat-progress-bar')?.getAttribute('aria-valuenow')).toBe('30');
  });

  it('never shows the load as finished early, and says when it takes longer than planned', () => {
    vi.setSystemTime(new Date('2026-12-16T10:25:00Z'));

    expect(show(RUNNING).text).toContain('the planned 3 min 20 s have passed');
  });

  it('has no progress bar of its own outside the load', () => {
    const { element } = show({ ...RUNNING, stage: 'AUDIT', plannedLoadEndAt: null });

    expect(element.querySelector('mat-progress-bar')?.getAttribute('mode')).toBe('indeterminate');
  });

  it('tells waiting, running and a silent worker apart', () => {
    const queued = { ...RUNNING, run: { ...RUNNING.run, state: 'QUEUED' as const } };
    expect(show({ ...queued, liveness: 'WAITING' }).text).toContain('has not taken this run yet');
    TestBed.resetTestingModule();
    expect(show(RUNNING).text).toContain('The worker is working on this run');
    TestBed.resetTestingModule();
    expect(show({ ...RUNNING, liveness: 'DISCONNECTED' }).text).toContain('no sign of life');
  });

  it('does not offer to cancel twice, or a run of the command line', () => {
    expect(show({ ...RUNNING, cancelRequested: true }).text).not.toContain('Cancel benchmark');
    TestBed.resetTestingModule();
    expect(show({ ...RUNNING, cancellable: false }).text).toContain('command line');
  });

  it('shows verdict and test data apart after the end, and offers the cleanup of kept data', () => {
    const { text } = show(FINISHED);

    expect(text).toContain('Verdict');
    expect(text).toContain('Pass');
    expect(text).toContain('Test data kept');
    expect(text).toContain('20261216-101500-a1b2c3-sustained-2');
    expect(text).toContain('Clean up test data');
    expect(text).toContain('Open report');
  });

  it('says why nothing was sent', () => {
    const run = { ...RUNNING.run, state: 'NOT_STARTED' as const };

    const { text } = show({
      ...RUNNING,
      run,
      liveness: null,
      detail: 'Cancelled before it started',
    });

    expect(text).toContain('No load was sent. Cancelled before it started');
    expect(text).not.toContain('Open report');
  });

  it('writes durations in whole seconds and minutes', () => {
    expect(duration(45_900)).toBe('45 s');
    expect(duration(125_000)).toBe('2 min 05 s');
    expect(duration(-3_000)).toBe('0 s');
  });
});

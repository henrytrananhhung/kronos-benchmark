import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BusyWith, WorkerStatus } from '~/shared/models/run.model';
import { busyNotice, BusyNoticeComponent, elapsed } from './busy-notice.component';

const RUN: BusyWith = {
  runId: 'r2',
  applicationId: 'parking-anna',
  applicationName: 'Anna parking',
  preset: 'race',
  requestedAt: '2026-12-20T10:00:00Z',
  queued: false,
  yours: false,
  startedBy: null,
  stage: 'EXECUTE',
  executionNumber: 1,
  executionCount: 1,
};

function worker(changes: Partial<WorkerStatus>): WorkerStatus {
  return {
    available: true,
    busy: true,
    activeRunId: null,
    blockedApplications: [],
    seenAt: null,
    pendingCleanups: [],
    busyWith: null,
    ...changes,
  };
}

describe('busyNotice', () => {
  it('says nothing while Kronos is free', () => {
    expect(busyNotice(worker({ busy: false }), 'parking-anna', null)).toBeNull();
    expect(busyNotice(null, 'parking-anna', null)).toBeNull();
  });

  it('tells a stranger only that Kronos is busy', () => {
    expect(busyNotice(worker({}), 'mine', null)).toEqual({
      heading: 'Kronos is busy with another benchmark',
      run: null,
      follow: null,
    });
  });

  it('tells a person with access that another person runs this application, without a run to follow', () => {
    const notice = busyNotice(worker({ busyWith: RUN }), 'parking-anna', null)!;
    expect(notice.heading).toBe('Another person is running a benchmark of this application');
    expect(notice.follow).toBeNull();
  });

  it('names who started it for the owner, who may follow the run', () => {
    const notice = busyNotice(
      worker({ activeRunId: 'r2', busyWith: { ...RUN, startedBy: 'ben@x' } }),
      'parking-anna',
      null,
    )!;
    expect(notice.heading).toBe('ben@x is running a benchmark of this application');
    expect(notice.follow).toBe('r2');
  });

  it('speaks of your own run, also while it waits, and not on the page that shows it', () => {
    const mine = { ...RUN, yours: true, queued: true, stage: null };
    expect(busyNotice(worker({ busyWith: mine }), 'parking-anna', null)!.heading).toBe(
      'Your benchmark is waiting to start',
    );
    expect(busyNotice(worker({ busyWith: mine }), 'parking-anna', 'r2')).toBeNull();
  });

  it('names another application by its name', () => {
    expect(busyNotice(worker({ busyWith: RUN }), 'other', null)!.heading).toBe(
      'Another person is running a benchmark of Anna parking',
    );
  });

  it('counts the time since the start', () => {
    const start = Date.parse('2026-12-20T10:00:00Z');
    expect(elapsed('2026-12-20T10:00:00Z', start + 42_000)).toBe('42 s');
    expect(elapsed('2026-12-20T10:00:00Z', start + 192_000)).toBe('3 min 12 s');
  });
});

describe('BusyNoticeComponent', () => {
  it('shows a banner with the stage and the application, and says that starting waits', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(BusyNoticeComponent);
    fixture.componentRef.setInput('worker', worker({ busyWith: { ...RUN, executionCount: 2 } }));
    fixture.componentRef.setInput('applicationId', 'parking-anna');
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    const banner = element.querySelector('kronos-message')!;
    expect(banner.getAttribute('data-kind')).toBe('warning');
    expect(banner.hasAttribute('data-banner')).toBe(true);
    expect(banner.querySelector('.symbol')!.textContent).toBe('!');
    const text = banner.textContent.replace(/\s+/g, ' ');
    expect(text).toContain('Running');
    expect(text).toContain('Stage: Load');
    expect(text).toContain('Execution 1 of 2');
    expect(text).toContain('Official race');
    expect(banner.querySelector('code.app-id')!.textContent).toBe('parking-anna');
    expect(text).toContain('starting a trial or a benchmark is disabled until it has ended');
    expect(banner.querySelector('a')).toBeNull();
  });
});

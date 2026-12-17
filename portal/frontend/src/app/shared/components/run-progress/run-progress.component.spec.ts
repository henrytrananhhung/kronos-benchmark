import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RunProgress } from '../../models/run.model';
import { RunProgressComponent } from './run-progress.component';

const RUNNING: RunProgress = {
  run: {
    runId: '20261216-101500-a1b2c3',
    applicationId: 'team-x',
    applicationName: 'Team X',
    preset: 'full',
    category: 'OFFICIAL',
    requestedAt: '2026-12-16T10:15:00Z',
    state: 'RUNNING',
    verdict: null,
    official: true,
    size: null,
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
};

describe('RunProgressComponent', () => {
  function show(progress: RunProgress) {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(RunProgressComponent);
    fixture.componentRef.setInput('progress', progress);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return { element, text: element.textContent };
  }

  it('marks the current stage and the workload', () => {
    const { element, text } = show(RUNNING);

    expect(element.querySelector('[aria-current="step"]')?.textContent).toContain('Load');
    expect(element.querySelectorAll('.done')).toHaveLength(3);
    expect(text).toContain('Workload 2 of 3');
    expect(text).toContain('Cancel benchmark');
  });

  it('does not offer to cancel twice, or a run of the command line', () => {
    expect(show({ ...RUNNING, cancelRequested: true }).text).not.toContain('Cancel benchmark');
    TestBed.resetTestingModule();
    expect(show({ ...RUNNING, cancellable: false }).text).toContain('command line');
  });

  it('warns when the worker is gone', () => {
    expect(show({ ...RUNNING, workerResponds: false }).text).toContain('no sign of life');
  });

  it('says why nothing was sent', () => {
    const run = { ...RUNNING.run, state: 'NOT_STARTED' as const };

    const { text } = show({ ...RUNNING, run, detail: 'Cancelled before it started' });

    expect(text).toContain('No load was sent. Cancelled before it started');
    expect(text).not.toContain('Open report');
  });
});

import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BenchmarkPageComponent } from './benchmark-page.component';

const APPLICATION = {
  id: 'team-x',
  name: 'Team X',
  baseUrl: 'http://x',
  updatedAt: '2026-12-16T10:00:00Z',
  valid: true,
  keySaved: true,
};

describe('BenchmarkPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<BenchmarkPageComponent>;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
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
    [APPLICATION, { available: true, activeRunId: 'other' }, 'Another benchmark is running'],
  ])('says why a benchmark cannot start', (application, worker, reason) => {
    pass(0);
    http.expectOne('/api/applications').flush([application]);
    http
      .expectOne('/api/worker')
      .flush({ activeRunId: null, blockedApplications: ['team-x'], ...worker });
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(reason);
    expect(element.textContent).toContain('Test data of an earlier benchmark');
    expect(element.querySelector<HTMLButtonElement>('[type="submit"]')!.disabled).toBe(true);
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

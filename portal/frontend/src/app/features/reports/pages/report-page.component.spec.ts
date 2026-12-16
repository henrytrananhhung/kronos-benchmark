import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ReportPageComponent } from './report-page.component';

const RESULT = {
  schemaVersion: '1',
  runId: 'r1',
  application: { id: 'team-x', name: 'Team X', baseUrl: 'http://x' },
  preset: 'full',
  startedAt: '2026-12-16T10:00:00Z',
  finishedAt: '2026-12-16T10:10:00Z',
  verdict: 'INCOMPLETE',
  provisional: true,
  provisionalReasons: ['The loss tolerance is a proposal'],
  cancelled: true,
  limits: { requestTimeoutMillis: 30000, settlementTimeoutSeconds: 120, lossTolerancePercent: 1 },
  executions: ['race', 'sustained-1'].map((id) => ({
    workload: { id, type: 'RACE', users: 1, spaces: 80, preAllocatedVUs: 1, maxVUs: 1 },
    batchId: id,
    verdict: id === 'race' ? 'PASS' : 'INCOMPLETE',
    metrics: null,
    matching: null,
    checks: [],
    preparation: null,
    generator: null,
    cleanup: null,
    notes: [],
  })),
  problems: ['sustained-1: The run was cancelled'],
};

describe('ReportPageComponent', () => {
  function create() {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(ReportPageComponent);
    fixture.componentRef.setInput('runId', 'r1');
    fixture.detectChanges();
    const request = TestBed.inject(HttpTestingController).expectOne('/api/runs/r1/result');
    return { fixture, request, element: fixture.nativeElement as HTMLElement };
  }

  it('keeps every workload visible, with the reasons and the downloads', () => {
    const { fixture, request, element } = create();
    request.flush(RESULT);
    fixture.detectChanges();

    const text = element.textContent;
    expect(text).toContain('Provisional');
    expect(text).toContain('Cancelled');
    expect(text).toContain('This is not a pass');
    expect(text).toContain('sustained-1: The run was cancelled');
    expect(element.querySelectorAll('kronos-execution-report')).toHaveLength(2);
    const links = [...element.querySelectorAll('a[download]')].map((a) => a.getAttribute('href'));
    expect(links).toEqual(['/api/runs/r1/result', '/api/runs/r1/evidence']);
  });

  it('leads to the state of the run when there is no result', () => {
    const { fixture, request, element } = create();
    request.flush(
      { code: 'NOT_FOUND', message: 'A result of this run does not exist' },
      {
        status: 404,
        statusText: 'Not Found',
      },
    );
    fixture.detectChanges();

    expect(element.textContent).toContain('does not exist');
    expect(element.querySelector('kronos-message a')?.getAttribute('href')).toBe('/run?run=r1');
  });
});

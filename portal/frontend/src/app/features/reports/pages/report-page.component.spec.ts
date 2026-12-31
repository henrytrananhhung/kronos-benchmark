import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { infrastructureOf } from '~/shared/testing/infrastructure';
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
    expect(text).toContain('neither a pass nor a proven failure');
    expect(text).toContain('sustained-1: The run was cancelled');
    expect(element.querySelectorAll('kronos-execution-report')).toHaveLength(2);
    const links = [...element.querySelectorAll('a[download]')].map((a) => a.getAttribute('href'));
    expect(links).toEqual(['/api/runs/r1/result', '/api/runs/r1/evidence']);
  });

  it.each([
    ['1', 'an older result that does not name it', {}],
    ['1', 'a result of version 1', { benchmark: { id: 'parking-reservation', version: '1' } }],
    ['2', 'a result of version 2', { benchmark: { id: 'parking-reservation', version: '2' } }],
  ])('shows benchmark definition version %s for %s', (version, _, recorded) => {
    const { fixture, request, element } = create();
    request.flush({ ...RESULT, ...recorded });
    fixture.detectChanges();

    expect(element.querySelector('header .run-facts')!.textContent).toContain(
      `Benchmark definition version ${version}`,
    );
  });

  it('names the errors of a passed run, which did not change its verdict', () => {
    const { fixture, request, element } = create();
    const metrics = {
      scheduled: 1000,
      submitted: 1000,
      dropped: 0,
      httpRequests: 2000,
      launchSpreadMillis: 30,
      total: {
        submitted: 1000,
        outcomes: {
          SUCCESS: 80,
          REJECTED: 906,
          PENDING: 0,
          CAPACITY_ERROR: 4,
          TECHNICAL_ERROR: 8,
          UNKNOWN: 2,
        },
        rejectionReasons: {},
        latency: null,
      },
      byOperation: {},
      series: [],
    };
    request.flush({
      ...RESULT,
      verdict: 'PASS',
      cancelled: false,
      problems: [],
      executions: [{ ...RESULT.executions[0], correctness: 'PASS', metrics }],
    });
    fixture.detectChanges();

    const row = element.querySelector('.verdict table.findings tbody tr')!;
    const errors = row.querySelectorAll('td')[4].textContent.replace(/\s+/g, ' ');
    expect(errors).toContain('14');
    expect(errors).toContain('1.4%');
    expect(element.textContent).toContain('so they do not change the verdict');
  });

  it('puts a known shortfall beside a passed result, so it is not read as the full workload', () => {
    const { fixture, request, element } = create();
    const metrics = {
      scheduled: 270_000,
      submitted: 269_999,
      dropped: 1,
      httpRequests: 269_999,
      launchSpreadMillis: null,
      total: {
        submitted: 269_999,
        outcomes: {
          SUCCESS: 269_999,
          REJECTED: 0,
          PENDING: 0,
          CAPACITY_ERROR: 0,
          TECHNICAL_ERROR: 0,
          UNKNOWN: 0,
        },
        rejectionReasons: {},
        latency: null,
      },
      byOperation: {},
      series: [],
    };
    const delivered = {
      id: 'performance.load-delivered',
      group: 'PERFORMANCE',
      status: 'REPORTED',
      description: 'Kronos sent the agreed load',
      expected: 'Every planned operation of the measured load sent',
      actual: '269999 of 270000 sent. Target not reached',
      evidence: 'OBSERVED',
      offenders: [],
      offenderCount: 0,
      hint: null,
    };
    request.flush({
      ...RESULT,
      verdict: 'PASS',
      cancelled: false,
      problems: [],
      executions: [
        {
          ...RESULT.executions[1],
          verdict: 'PASS',
          correctness: 'PASS',
          metrics,
          checks: [delivered],
        },
      ],
    });
    fixture.detectChanges();

    const overview = element.querySelector('.verdict')!;
    expect(overview.querySelector('p .shortfall-tag')!.textContent).toContain(
      'Workload target not reached',
    );
    const note = overview.querySelector('.shortfall')!.textContent.replace(/\s+/g, ' ');
    expect(note).toContain('sustained-1: 269,999 of 270,000 planned operations sent (99.99%)');
    expect(note).toContain('does not show that the application handled the full official workload');
    expect(overview.querySelector('table.findings tbody td')!.textContent).toContain(
      'Target not reached',
    );
    expect(overview.textContent).not.toContain('100.00%');
  });

  it('puts what failed at the top, over all executions, and leads to the row that holds it', () => {
    const { fixture, request, element } = create();
    const check = {
      id: 'reservation.unique-space',
      group: 'RESERVATION',
      status: 'FAIL',
      description: 'No space is given to two users',
      expected: 'At most one user per space',
      actual: '42 spaces reserved',
      evidence: 'BOTH',
      offenders: ['space 7'],
      offenderCount: 5,
      hint: null,
    };
    const missing = {
      ...check,
      id: 'financial.balance',
      group: 'FINANCIAL',
      status: 'INCOMPLETE',
      description: 'Balances add up',
      actual: 'The audit could not be read',
      offenderCount: 0,
    };
    request.flush({
      ...RESULT,
      verdict: 'FAIL',
      problems: [],
      executions: [
        { ...RESULT.executions[0], checks: [missing] },
        { ...RESULT.executions[1], checks: [check, { ...missing, status: 'PASS' }] },
      ],
    });
    fixture.detectChanges();

    const box = element.querySelector('#overview .failures')!;
    expect(box.querySelector('h3')!.textContent).toBe('What failed or could not be judged');
    const found = [...box.querySelectorAll('li')].map((item) =>
      item.textContent.replace(/\s+/g, ' ').trim(),
    );
    expect(found).toEqual([
      '✕Fail sustained-1: No space is given to two users Found: 42 spaces reserved (5 affected, such as space 7)',
      '?Incomplete race: Balances add up Found: The audit could not be read',
    ]);

    const row = element.querySelector<HTMLDetailsElement>(
      '[id="functional-double-booking-sustained-1"]',
    )!;
    row.open = false;
    const scrolled = vi.fn();
    row.scrollIntoView = scrolled;
    box.querySelector('button')!.click();
    expect(row.open).toBe(true);
    expect(scrolled).toHaveBeenCalled();
  });

  it('shows no such box when nothing failed, and still names what no benchmark verifies', () => {
    const { fixture, request, element } = create();
    request.flush({ ...RESULT, verdict: 'PASS', problems: [] });
    fixture.detectChanges();

    expect(element.querySelector('.failures')).toBeNull();
    const coverage = element.querySelector('.coverage')!.textContent.replace(/\s+/g, ' ');
    expect(coverage).toContain('Not verified by any benchmark of Kronos');
    expect(coverage).toContain('first come, first served');
    expect(coverage).toContain('the encryption of passwords');
  });

  it('marks no shortfall when the whole load was sent', () => {
    const { fixture, request, element } = create();
    request.flush(RESULT);
    fixture.detectChanges();

    expect(element.querySelector('.shortfall, .shortfall-tag')).toBeNull();
  });

  it('offers the evidence only to who may see the setup in it', async () => {
    const { fixture, request, element } = create();
    request.flush({ ...RESULT, problems: [] });
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.inject(HttpTestingController)
      .expectOne('/api/runs/r1')
      .flush({
        run: { runId: 'r1', state: 'FINISHED', cleanup: null, owner: 'anna@x', mayShare: false },
        pendingCleanup: null,
      });
    fixture.detectChanges();

    const links = [...element.querySelectorAll('a[download]')].map((a) => a.getAttribute('href'));
    expect(links).toEqual(['/api/runs/r1/result']);
  });

  it('names the application and shows its kept test data apart from the verdict', async () => {
    const { fixture, request, element } = create();
    request.flush({ ...RESULT, verdict: 'PASS', problems: [] });
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.inject(HttpTestingController)
      .expectOne('/api/runs/r1')
      .flush({
        run: { runId: 'r1', state: 'FINISHED', verdict: 'PASS', cleanup: 'KEPT' },
        pendingCleanup: {
          runId: 'r1',
          applicationId: 'team-x',
          baseUrl: 'http://x',
          batchIds: ['b1'],
          state: 'KEPT',
          problem: null,
          problemAt: null,
        },
      });
    fixture.detectChanges();

    expect(element.querySelector('header kronos-app-identity strong')!.textContent).toBe('team-x');
    expect(element.querySelector('header .run-facts')!.textContent).toContain('Run ID r1');
    const data = element.querySelector('kronos-pending-cleanup')!.textContent;
    expect(data).toContain('Test data kept');
    expect(data).toContain('b1');
    expect(data).toContain('Clean up test data');
    expect(element.querySelector('.verdict')!.textContent).toContain('Pass');
  });

  it('shows a report that somebody else shared, without what is private', async () => {
    const { fixture, request, element } = create();
    const check = {
      id: 'reservation.unique-space',
      group: 'RESERVATION',
      status: 'FAIL',
      description: 'One user per space',
      expected: '0',
      actual: '2 doubles',
      evidence: 'OBSERVED',
      offenders: [],
      offenderCount: 2,
      hint: null,
    };
    request.flush({
      ...RESULT,
      shared: true,
      application: { id: 'team-x', name: 'Team X' },
      problems: [],
      executions: RESULT.executions.map(({ batchId: _, ...execution }) => ({
        ...execution,
        checks: [check],
      })),
    });
    const http = TestBed.inject(HttpTestingController);
    await new Promise((resolve) => setTimeout(resolve, 0));
    http.expectOne('/api/runs/r1').flush({
      run: { runId: 'r1', state: 'FINISHED', cleanup: null, owner: 'anna@x', visibility: 'SHARED' },
      pendingCleanup: null,
    });
    fixture.detectChanges();
    http.expectOne('/api/me').flush({ email: 'ben@x', admin: false, mode: 'IAP' });
    fixture.detectChanges();

    const text = element.textContent;
    expect(text).toContain('Shared report of anna@x');
    expect(text).toContain('Only the owner of the report can see which');
    expect(text).not.toContain('No address');
    expect(text).not.toContain('Batch ID');
    expect(text).not.toContain('Evidence (ZIP)');
    expect(element.querySelectorAll('kronos-execution-report')).toHaveLength(2);
    // Links within the report move around in it; no other action is offered.
    const actions = [...element.querySelectorAll('button:not(.plain-link)')].map((b) =>
      b.textContent.trim(),
    );
    expect(actions).toEqual(['Print or save as PDF']);
  });

  it('shows the login check apart from the result, and only when there is one', () => {
    const { fixture, request, element } = create();
    request.flush({
      ...RESULT,
      verdict: 'PASS',
      problems: [],
      conformance: {
        status: 'FAIL',
        checks: [
          {
            id: 'authentication.spaces',
            group: 'AUTHENTICATION',
            status: 'FAIL',
            description: 'The API for views refuses a request without a valid login',
            expected: 'HTTP 401 or 403',
            actual: 'without a login: HTTP 200, successful',
            evidence: 'OBSERVED',
            offenders: ['without a login: HTTP 200, successful'],
            offenderCount: 1,
            hint: 'Check the login',
          },
        ],
        cleanup: { confirmed: true, detail: 'clean' },
      },
    });
    fixture.detectChanges();

    const section = element.querySelector('.login-check');
    expect(section?.querySelector('h2')?.textContent).toContain('not part of the result');
    expect(section?.textContent).toContain('HTTP 200, successful');
    expect(element.querySelector('.verdict')?.getAttribute('data-verdict')).toBe('PASS');
  });

  it('shows no login check for older results', () => {
    const { fixture, request, element } = create();
    request.flush(RESULT);
    fixture.detectChanges();

    expect(element.querySelector('.login-check')).toBeNull();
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

  it('follows pending infrastructure measurements, and collects them again on request', () => {
    vi.useFakeTimers();
    try {
      const { fixture, request, element } = create();
      const http = TestBed.inject(HttpTestingController);
      const url = '/api/runs/r1/infrastructure';
      request.flush({ ...RESULT, executions: [RESULT.executions[0]] });
      vi.advanceTimersByTime(0);
      http
        .expectOne(url)
        .flush(infrastructureOf({ status: 'PENDING', pending: true, resources: [] }));
      fixture.detectChanges();
      expect(element.textContent).toContain('Pending');

      vi.advanceTimersByTime(30_000);
      http.expectOne(url).flush(infrastructureOf({ status: 'PARTIAL', collectable: true }));
      fixture.detectChanges();
      expect(element.textContent).toContain('Partly collected');
      vi.advanceTimersByTime(60_000);
      http.expectNone(url);

      element.querySelector<HTMLButtonElement>('.state button')!.click();
      http
        .expectOne({ method: 'POST', url })
        .flush(infrastructureOf({ status: 'PENDING', pending: true }));
      vi.advanceTimersByTime(0);
      http.expectOne({ method: 'GET', url }).flush(infrastructureOf());
      fixture.detectChanges();
      expect(element.textContent).toContain('Collected');
    } finally {
      vi.useRealTimers();
    }
  });

  it('shows the official record beside the verdict, which stays as it is', () => {
    vi.useFakeTimers();
    try {
      const { fixture, request, element } = create();
      request.flush(RESULT);
      vi.advanceTimersByTime(0);
      TestBed.inject(HttpTestingController)
        .expectOne('/api/runs/r1/infrastructure')
        .flush(
          infrastructureOf({
            official: {
              record: 'EVIDENCE_INCOMPLETE',
              evidence: 'INCOMPLETE',
              reasons: ['Cloud Run service 1: no configuration from after the load'],
              nextAttemptAt: null,
            },
          }),
        );
      fixture.detectChanges();
      const overview = element.querySelector('#overview')!.textContent;
      expect(overview).toContain('Official, infrastructure evidence incomplete');
      expect(overview).toContain('no configuration from after the load');
      expect(
        element.querySelector('#overview kronos-status-indicator.large')!.textContent,
      ).toContain('Incomplete');
    } finally {
      vi.useRealTimers();
    }
  });

  it('keeps the report when the infrastructure cannot be read', () => {
    vi.useFakeTimers();
    try {
      const { fixture, request, element } = create();
      request.flush(RESULT);
      vi.advanceTimersByTime(0);
      TestBed.inject(HttpTestingController)
        .expectOne('/api/runs/r1/infrastructure')
        .flush(null, { status: 500, statusText: 'Error' });
      fixture.detectChanges();
      expect(element.textContent).toContain('The portal answered with an error (HTTP 500)');
      expect(element.textContent).toContain('Provisional');
    } finally {
      vi.useRealTimers();
    }
  });
});

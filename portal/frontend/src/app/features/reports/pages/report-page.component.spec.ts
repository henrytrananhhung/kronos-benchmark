import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ExecutionResult, RunResult } from '~/shared/models/result.model';
import {
  checkOf,
  executionOf,
  generatorOf,
  metricsOf,
  raceOf,
  resultOf,
} from '~/shared/testing/execution';
import { infrastructureOf, metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { wordsOf } from '~/shared/testing/text';
import { ChartListComponent } from '../components/chart-list/chart-list.component';
import { DeliverySectionComponent } from '../components/delivery-section/delivery-section.component';
import { stubCharts } from '../components/time-chart/time-chart.stub';
import { ReportPageComponent } from './report-page.component';

const RUN = '/api/runs/r1';
const INFRASTRUCTURE = '/api/runs/r1/infrastructure';
const SEVERAL = [raceOf(), executionOf()];

describe('ReportPageComponent', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    stubCharts(ChartListComponent, DeliverySectionComponent);
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
  });
  afterEach(() => vi.useRealTimers());

  function create() {
    const fixture = TestBed.createComponent(ReportPageComponent);
    fixture.componentRef.setInput('runId', 'r1');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const element = fixture.nativeElement as HTMLElement;
    /** Answers the request that the page has sent, and draws the answer. */
    const answer = (url: string, body: object | null, method = 'GET') => {
      vi.advanceTimersByTime(0);
      http.expectOne({ method, url }).flush(body);
      fixture.detectChanges();
    };
    return { fixture, http, element, answer };
  }
  function show(changes: Partial<RunResult> = {}) {
    const page = create();
    page.answer('/api/runs/r1/result', resultOf(changes));
    return page;
  }
  const titles = (element: HTMLElement, tag: string) =>
    [...element.querySelectorAll(tag)].map(wordsOf);
  const downloads = (element: HTMLElement) =>
    [...element.querySelectorAll('a[download]')].map((link) => link.getAttribute('href'));

  it('separates what is evaluated, what is only reported, and the evidence', () => {
    const { element } = show();

    expect(titles(element, 'h2')).toEqual([
      'Summary',
      'Functional Evaluation',
      'Non-functional Evaluation',
      'Appendix',
    ]);
    expect(titles(element, '.report-part h4[id]')).toEqual([
      'Business correctness',
      'Evidence and execution integrity',
      'Requirements not verified',
      'Workload delivery',
      'Performance',
      'Infrastructure',
      'Load generator diagnostics',
    ]);
    expect(wordsOf(element.querySelector('#functional .purpose'))).toBe(
      'Evaluated. Only business correctness and its evidence decide the verdict.',
    );
    expect(wordsOf(element.querySelector('#non-functional .purpose'))).toBe(
      'Reported, not judged. These measurements do not change the verdict.',
    );
  });

  it('says so when the check of the load decided the verdict', () => {
    const unexplained = checkOf('performance.load-delivered', { status: 'INVALID' });
    const { element } = show({
      verdict: 'INVALID',
      executions: [executionOf({ checks: [checkOf('financial.price'), unexplained] })],
    });

    expect(wordsOf(element.querySelector('#functional .purpose'))).toContain(
      'in this run, the check of the load decide the verdict',
    );
    expect(wordsOf(element.querySelector('#non-functional .purpose'))).toContain(
      'except the check of the load in this run',
    );
  });

  it('shows every workload in each part, and explains a part only once', () => {
    const { element } = show({ executions: SEVERAL });

    for (const part of ['functional', 'non-functional', 'appendix']) {
      const names = titles(element, `#${part} > .workload > h3:not(.cdk-visually-hidden)`);
      expect(names).toEqual(['race', 'sustained-1']);
    }
    const first = element.querySelector('#non-functional-race')!;
    const second = element.querySelector('#non-functional-sustained-1')!;
    expect(first.querySelectorAll('.intro').length).toBeGreaterThan(0);
    expect(second.querySelector('.intro')).toBeNull();
  });

  it('leads to every part that the navigation names', () => {
    for (const executions of [SEVERAL, [executionOf()]]) {
      const { element } = show({ executions });
      const reached: string[] = [];
      element.querySelectorAll<HTMLElement>('[id]').forEach((part) => {
        part.scrollIntoView = () => reached.push(part.id);
      });
      const buttons = element.querySelectorAll<HTMLButtonElement>(
        'kronos-section-navigation button',
      );
      buttons.forEach((button) => button.click());

      expect(buttons.length).toBeGreaterThan(8);
      expect(new Set(reached).size).toBe(buttons.length);
    }
  });

  it('opens the row that a finding of the summary leads to', () => {
    const broken = checkOf('reservation.unique-space', { status: 'FAIL' });
    const { element } = show({ verdict: 'FAIL', executions: [executionOf({ checks: [broken] })] });
    const row = element.querySelector<HTMLDetailsElement>(
      '[id="functional-double-booking-sustained-1"]',
    )!;
    row.open = false;
    const scrolled = vi.fn();
    row.scrollIntoView = scrolled;

    element.querySelector<HTMLButtonElement>('#overview .failures button')!.click();
    expect(row.open).toBe(true);
    expect(scrolled).toHaveBeenCalled();
  });

  it('opens every detail for the print', () => {
    const { element } = show({ provisional: true, provisionalReasons: ['A proposal'] });
    const closed = () =>
      [...element.querySelectorAll('details')].filter(({ open }) => !open).length;
    expect(closed()).toBeGreaterThan(3);

    window.dispatchEvent(new Event('beforeprint'));
    expect(closed()).toBe(0);
  });

  it('prints every check once, in an appendix that starts on its own page', () => {
    const checks = [
      checkOf('reservation.unique-space', { status: 'FAIL' }),
      checkOf('reconciliation.records'),
      checkOf('performance.served', { status: 'REPORTED' }),
    ];
    const { element } = show({ verdict: 'FAIL', executions: [executionOf({ checks })] });
    const tables = [...element.querySelectorAll('kronos-checks-table')];
    const printed = tables.filter((table) => !table.classList.contains('print:hidden'));

    expect(tables).toHaveLength(4);
    expect(printed.map((table) => table.closest('.report-part')!.id)).toEqual(['appendix']);
    expect(printed[0].querySelectorAll('kronos-status-indicator')).toHaveLength(checks.length);
    expect(element.querySelector('#appendix')!.classList).toContain('print-page');
  });

  it.each([
    ['full', 'Official benchmark · full'],
    ['trial', 'Integration trial: not an official benchmark, and not proof of performance'],
    ['custom', 'Custom benchmark: never official'],
  ] as const)('says what kind of benchmark %s is', (preset, words) => {
    const { element } = show({ preset });

    expect(wordsOf(element.querySelector('header .run-facts'))).toContain(words);
  });

  it.each([
    ['1', 'an older result that does not name it', {}],
    ['1', 'a result of version 1', { benchmark: { id: 'parking-reservation', version: '1' } }],
    ['2', 'a result of version 2', { benchmark: { id: 'parking-reservation', version: '2' } }],
  ])('shows benchmark definition version %s for %s', (version, _, recorded) => {
    const { element } = show(recorded);

    const facts = titles(element, 'header .run-facts').join();
    expect(facts).toMatch(/\((GMT|UTC).*\) · Run ID r1/);
    expect(facts).toContain(`Benchmark definition version ${version}`);
  });

  it('offers the evidence only to who may see the setup in it', () => {
    const { element, answer } = show();
    expect(downloads(element)).toEqual([`${RUN}/result`, `${RUN}/evidence`]);

    answer(RUN, {
      run: { runId: 'r1', state: 'FINISHED', cleanup: null, owner: 'anna@x', mayShare: false },
      pendingCleanup: null,
    });
    expect(downloads(element)).toEqual([`${RUN}/result`]);
  });

  it('names the application and shows its kept test data apart from the verdict', () => {
    const { element, answer } = show();
    answer(RUN, {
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

    expect(wordsOf(element.querySelector('header kronos-app-identity strong'))).toBe('team-x');
    const data = wordsOf(element.querySelector('kronos-pending-cleanup'));
    expect(data).toContain('Test data kept');
    expect(data).toContain('b1');
    expect(data).toContain('Clean up test data');
    expect(wordsOf(element.querySelector('.verdict'))).toContain('Pass');
  });

  it('shows a report that somebody else shared, without what is private', () => {
    const affected = checkOf('reservation.unique-space', { status: 'FAIL', offenderCount: 2 });
    const { fixture, element, http, answer } = show({
      shared: true,
      application: { id: 'team-x', name: 'Team X' },
      executions: [executionOf({ batchId: undefined, checks: [affected] })],
    });
    answer(RUN, {
      run: { runId: 'r1', state: 'FINISHED', cleanup: null, owner: 'anna@x', visibility: 'SHARED' },
      pendingCleanup: null,
    });
    http.expectOne('/api/me').flush({ email: 'ben@x', admin: false, mode: 'IAP' });
    fixture.detectChanges();

    const text = wordsOf(element);
    expect(text).toContain('Shared report of anna@x');
    expect(text).toContain('Only the owner of the report can see which');
    expect(text).not.toMatch(/No address|Batch ID|evidence \(ZIP\)/i);
    // Links within the report move around in it; no other action is offered.
    const actions = [...element.querySelectorAll('button:not(.plain-link)')]
      .filter((button) => !button.closest('kronos-section-navigation'))
      .map(wordsOf);
    expect(actions).toEqual(['Print or save as PDF']);
  });

  it('shows the login check apart from the result, and only when there is one', () => {
    const open = checkOf('authentication.spaces', {
      status: 'FAIL',
      actual: 'without a login: HTTP 200, successful',
    });
    const { element } = show({
      conformance: {
        status: 'FAIL',
        checks: [open],
        cleanup: { confirmed: true, detail: 'clean' },
      },
    });

    const section = element.querySelector('#appendix .login-check')!;
    expect(wordsOf(section.querySelector('h3'))).toBe('Login check: not part of the result');
    expect(wordsOf(section)).toContain('HTTP 200, successful');
    expect(element.querySelector('.verdict')!.getAttribute('data-verdict')).toBe('PASS');
    expect(show().element.querySelector('.login-check')).toBeNull();
  });

  it('shows a run that ended before its first workload', () => {
    const { element } = show({ verdict: 'INCOMPLETE', executions: [], problems: ['Seed failed'] });

    expect(titles(element, 'h2')).toEqual(['Summary', 'Functional Evaluation']);
    expect(wordsOf(element.querySelector('#overview'))).toContain('No workload was reached.');
    expect(wordsOf(element.querySelector('#overview'))).toContain('Seed failed');
  });

  it('leads to the state of the run when there is no result', () => {
    const { fixture, http, element } = create();
    http
      .expectOne('/api/runs/r1/result')
      .flush(
        { code: 'NOT_FOUND', message: 'A result of this run does not exist' },
        { status: 404, statusText: 'Not Found' },
      );
    fixture.detectChanges();

    expect(wordsOf(element)).toContain('does not exist');
    expect(element.querySelector('kronos-message a')!.getAttribute('href')).toBe('/run?run=r1');
  });

  it('follows pending infrastructure measurements, and collects them again on request', () => {
    const { element, http, answer } = show();
    const state = () => wordsOf(element.querySelector('.state'));
    const pending = infrastructureOf({ status: 'PENDING', pending: true, resources: [] });

    answer(INFRASTRUCTURE, pending);
    expect(state()).toContain('Pending');

    vi.advanceTimersByTime(30_000);
    answer(INFRASTRUCTURE, infrastructureOf({ status: 'PARTIAL', collectable: true }));
    expect(state()).toContain('Partly collected');
    vi.advanceTimersByTime(60_000);
    http.expectNone(INFRASTRUCTURE);

    element.querySelector<HTMLButtonElement>('.state button')!.click();
    answer(INFRASTRUCTURE, pending, 'POST');
    answer(INFRASTRUCTURE, infrastructureOf());
    expect(state()).toContain('Collected');
  });

  it('shows the official record beside the verdict, which stays as it is', () => {
    const { element, answer } = show({ verdict: 'INCOMPLETE' });
    const reasons = ['Cloud Run service 1: no configuration from after the load'];
    answer(
      INFRASTRUCTURE,
      infrastructureOf({
        official: {
          record: 'EVIDENCE_INCOMPLETE',
          evidence: 'INCOMPLETE',
          reasons,
          nextAttemptAt: null,
        },
      }),
    );

    expect(wordsOf(element.querySelector('#overview'))).toContain(reasons[0]);
    expect(wordsOf(element.querySelector('#overview .large'))).toBe('?Incomplete');
  });

  it('keeps the report when the infrastructure cannot be read', () => {
    const { fixture, http, element } = show();
    vi.advanceTimersByTime(0);
    http.expectOne(INFRASTRUCTURE).flush(null, { status: 500, statusText: 'Error' });
    fixture.detectChanges();

    expect(wordsOf(element)).toContain('The portal answered with an error (HTTP 500)');
    expect(wordsOf(element.querySelector('.cards'))).toContain('10.0 req/s');
  });

  it('shows no number below zero anywhere, and hides no failure for it', () => {
    const { element, answer } = show({
      verdict: 'FAIL',
      problems: ['Difference: -4 ms'],
      provisional: true,
      provisionalReasons: ['Open operations grow by -3.2 per second, at most 15.0 are allowed'],
      executions: [brokenExecution()],
    });
    const metrics = ['cpu', 'concurrency', 'answers5xx', 'latencyP95', 'natDrops'].map((id) =>
      metricOf({ id, overall: -4, highestMinute: -2, points: [{ second: -30, value: -5 }] }),
    );
    const measured = { executions: [{ executionId: 'sustained-1', metrics }] };
    answer(
      INFRASTRUCTURE,
      infrastructureOf({ resources: [resourceOf(measured)], kronos: resourceOf(measured) }),
    );

    const labels = [...element.querySelectorAll('[aria-label], [title]')].map(
      (part) => `${part.getAttribute('aria-label')} ${part.getAttribute('title')}`,
    );
    const text = wordsOf(element);
    // The name of the workload is the only thing with a number behind a hyphen.
    expect((text + labels.join()).replaceAll('sustained-1', '')).not.toMatch(/[-−]\d/);
    expect(text).toContain('Invalid measurement');
    expect(text).toContain('Found: lowest balance 1,000 below zero');
    expect(text).toContain('Open work shrank by 3.2 operations per second');
    expect(text).toContain('Open operations shrink by 3.2 per second');
  });

  /** A result in which every number is below zero, and whose checks found a real violation. */
  function brokenExecution(): ExecutionResult {
    const latency = { samples: -1, min: -1, p50: -2, p95: -3, p99: -4, max: -5, mean: -2 };
    const counts = { SUCCESS: -3, REJECTED: -3, PENDING: -3 };
    const errors = { CAPACITY_ERROR: -3, TECHNICAL_ERROR: 3, UNKNOWN: -3 };
    const part = {
      submitted: -7,
      outcomes: { ...counts, ...errors },
      rejectionReasons: { SPACE_TAKEN: -2 },
      latency,
      errorStatuses: { TECHNICAL_ERROR: { '404': -2 } },
    };
    const later = { accepted: -1, completed: -2, outstanding: -3, withoutTime: -4, latency };
    const matches = { BY_ID: -1, BY_REQUEST: -2, AMBIGUOUS: -3, MISSING: -4 };
    const second = { scheduled: -1, submitted: -2, completed: -3, outstanding: -4, errors: -5 };
    return executionOf({
      batchId: 'batch',
      planned: { reserve: -5, spaces: -6, deposit: -7 },
      metrics: metricsOf({
        scheduled: -10,
        submitted: -20,
        dropped: -30,
        launchSpreadMillis: -50,
        total: part,
        byOperation: { reserve: part, deposit: part },
        series: Array.from({ length: 12 }, (_, at) => ({
          second: at,
          ...second,
          p50: -6,
          p95: -7,
          p99: -8,
        })),
        completion: {
          total: later,
          byOperation: { reserve: later, deposit: later },
          openAtLoadEnd: -1,
          backlogGrowthPerSecond: -3.2,
          settled: true,
          settlementMillis: -100,
          clockUncertaintyMillis: -5,
        },
      }),
      generator: generatorOf({
        k6ExitCode: -1,
        availableProcessors: -6,
        averageCpuPercent: -2.5,
        peakCpuPercent: -3,
        peakVUs: -2,
        network: { ...generatorOf().network!, receivedBytes: -7, retransmittedSegments: -1 },
        transportErrors: { TIMEOUT: -4 },
      }),
      matching: { reservations: matches, deposits: matches },
      preparation: { operations: -1, planBytes: -2, durationMillis: -3 },
      cleanup: { confirmed: false, detail: 'left -3 records' },
      notes: ['Difference: -4 ms'],
      checks: [
        checkOf('financial.balance', {
          status: 'FAIL',
          expected: 'no less than -1',
          actual: 'lowest balance -1000',
          offenders: ['user u1: closing -1000, below zero'],
          offenderCount: 1,
          hint: 'Look at -1000',
        }),
        checkOf('performance.keeps-pace', {
          actual: 'Open operations grow by -3.2 per second, at most 15.0 are allowed',
        }),
      ],
    });
  }
});

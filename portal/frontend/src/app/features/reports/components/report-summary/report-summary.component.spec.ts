import { TestBed } from '@angular/core/testing';
import { OfficialStatus } from '~/shared/models/monitoring.model';
import { Check, RunResult } from '~/shared/models/result.model';
import { checkOf, executionOf, metricsOf, raceOf, resultOf } from '~/shared/testing/execution';
import { wordsOf } from '~/shared/testing/text';
import { ReportSummaryComponent } from './report-summary.component';

describe('ReportSummaryComponent', () => {
  function show(changes: Partial<RunResult> = {}, official: OfficialStatus | null = null) {
    const fixture = TestBed.createComponent(ReportSummaryComponent);
    const chosen: string[] = [];
    fixture.componentInstance.jump.subscribe((id) => chosen.push(id));
    fixture.componentRef.setInput('report', resultOf(changes));
    fixture.componentRef.setInput('official', official);
    fixture.detectChanges();
    return { element: fixture.nativeElement as HTMLElement, chosen };
  }
  const sent = (submitted: number, status: Check['status'] = 'REPORTED') =>
    executionOf({
      checks: [checkOf('performance.load-delivered', { status })],
      metrics: metricsOf({ scheduled: 10_000, submitted, dropped: 10_000 - submitted }),
    });

  it('says what the verdict means, and everything that limits it', () => {
    const { element } = show({
      verdict: 'INCOMPLETE',
      provisional: true,
      provisionalReasons: ['The loss tolerance is a proposal'],
      cancelled: true,
      problems: ['sustained-1: The run was cancelled'],
    });

    expect(element.querySelector('.verdict')!.getAttribute('data-verdict')).toBe('INCOMPLETE');
    expect(wordsOf(element.querySelector('.verdict > p'))).toBe('?Incomplete ProvisionalCancelled');
    expect(wordsOf(element.querySelector('.meaning'))).toContain(
      'neither a pass nor a proven failure of the application',
    );
    expect(wordsOf(element.querySelector('.problems'))).toContain('The run was cancelled');
    const provisional = element.querySelector<HTMLDetailsElement>('details.provisional')!;
    expect(provisional.open).toBe(false);
    expect(wordsOf(provisional.querySelector('summary'))).toBe(
      'Why the result is provisional: 1 proposed limit waits for approval',
    );
    expect(wordsOf(provisional)).toContain('Used limits: 1% loss, 30 s for a request, 120 s for');
  });

  it('puts what failed first, over all workloads, and leads to the row that holds it', () => {
    const race = raceOf({
      checks: [
        checkOf('financial.balance', {
          status: 'INCOMPLETE',
          actual: 'The audit could not be read',
        }),
      ],
    });
    const broken = checkOf('reservation.unique-space', {
      status: 'FAIL',
      actual: '42 spaces reserved',
      offenders: ['space 7'],
      offenderCount: 5,
    });
    const sustained = executionOf({ checks: [broken, checkOf('financial.balance')] });
    const { element, chosen } = show({ verdict: 'FAIL', executions: [race, sustained] });

    const box = element.querySelector('.failures')!;
    expect(wordsOf(box.querySelector('h3'))).toBe('What failed or could not be judged');
    expect([...box.querySelectorAll('li')].map(wordsOf)).toEqual([
      '✕Fail sustained-1: Rule reservation.unique-space Found: 42 spaces reserved (5 affected, such as space 7)',
      '?Incomplete race: Rule financial.balance Found: The audit could not be read',
    ]);
    box.querySelector('button')!.click();
    expect(chosen).toEqual(['functional-double-booking-sustained-1']);
  });

  it('has no such list when nothing failed, and still says what is not verified', () => {
    const { element, chosen } = show();

    expect(element.querySelector('.failures, .problems, .provisional')).toBeNull();
    const coverage = element.querySelector('.coverage')!;
    expect(wordsOf(coverage)).toContain('Not every requirement of the project is verified');
    coverage.querySelector('button')!.click();
    expect(chosen).toEqual(['unverified']);
  });

  it.each([
    ['everything was sent', sent(10_000)],
    ['less than 5% is missing', sent(9_501)],
    ['there are no measurements', executionOf({ metrics: null })],
    ['the worker reported no delivery', executionOf({ metrics: sent(5_000).metrics })],
  ])('gives no warning about the delivery when %s', (_, execution) => {
    const { element } = show({ executions: [execution] });

    expect(element.querySelector('.shortfall, .shortfall-tag')).toBeNull();
    expect(wordsOf(element)).not.toContain('shortfall');
  });

  it('warns from exactly 5% on, with the numbers, and changes no verdict for it', () => {
    const { element, chosen } = show({ executions: [sent(9_500)] });

    expect(element.querySelector('.verdict')!.getAttribute('data-verdict')).toBe('PASS');
    expect(wordsOf(element.querySelector('.verdict > p'))).toBe(
      '✓Pass Workload delivery shortfall',
    );
    const warning = element.querySelector('kronos-message.shortfall')!;
    expect(warning.getAttribute('data-kind')).toBe('warning');
    expect(wordsOf(warning)).toContain(
      '9,500 of 10,000 planned requests sent (95.00%), 500 not sent. See “Load generator diagnostics”.',
    );
    expect(wordsOf(warning)).toContain(
      'It does not show that the application handled the whole configured load.',
    );
    warning.querySelector('button')!.click();
    expect(chosen).toEqual(['generator-sustained-1']);
  });

  it('names only the workloads with a large shortfall', () => {
    const other = sent(9_600);
    const small = { ...other, workload: { ...other.workload, id: 'sustained-2' } };
    const { element } = show({ executions: [sent(9_000), small] });

    expect([...element.querySelectorAll('.shortfall li')].map(wordsOf)).toEqual([
      'sustained-1: 9,000 of 10,000 planned requests sent (90.00%), 1,000 not sent. See “Load generator diagnostics”.',
    ]);
  });

  it('shows a shortfall that needs a review as a finding, and not as a warning as well', () => {
    const { element } = show({ verdict: 'INVALID', executions: [sent(9_000, 'INVALID')] });

    expect(element.querySelectorAll('.failures li')).toHaveLength(1);
    expect(element.querySelector('.shortfall, .shortfall-tag')).toBeNull();
  });

  it('shows the official record beside the verdict, which stays as it is', () => {
    const { element } = show(
      {},
      {
        record: 'EVIDENCE_INCOMPLETE',
        evidence: 'INCOMPLETE',
        reasons: ['Cloud Run service 1: no configuration from after the load'],
        nextAttemptAt: null,
      },
    );

    const record = wordsOf(element.querySelector('kronos-official-record'));
    expect(record).toContain('Official, infrastructure evidence incomplete');
    expect(record).toContain('no configuration from after the load');
    expect(wordsOf(element.querySelector('kronos-status-indicator.large'))).toBe('✓Pass');
  });
});

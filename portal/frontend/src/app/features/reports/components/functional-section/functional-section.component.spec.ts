import { TestBed } from '@angular/core/testing';
import { ExecutionResult } from '~/shared/models/result.model';
import { checkOf, executionOf } from '~/shared/testing/execution';
import { wordsOf } from '~/shared/testing/text';
import { FunctionalSectionComponent } from './functional-section.component';

describe('FunctionalSectionComponent', () => {
  function show(execution: ExecutionResult, explained = true) {
    const fixture = TestBed.createComponent(FunctionalSectionComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.componentRef.setInput('explained', explained);
    fixture.detectChanges();
    const [correctness, evidence] = (fixture.nativeElement as HTMLElement).querySelectorAll(
      'section',
    );
    return { correctness, evidence };
  }
  const checks = [
    checkOf('reservation.unique-space'),
    checkOf('performance.served', { status: 'REPORTED' }),
    checkOf('reconciliation.records', { status: 'INCOMPLETE' }),
  ];

  it('separates the evaluated rules from the evidence behind them, without the load', () => {
    const { correctness, evidence } = show(executionOf({ checks, correctness: 'INCOMPLETE' }));

    expect(wordsOf(correctness)).toMatch(/^Business correctness \?Incomplete/);
    expect(wordsOf(correctness)).toContain('No duplicate parking reservations');
    expect(wordsOf(evidence)).toMatch(/^Evidence and execution integrity Supports the result/);
    expect(wordsOf(evidence)).toContain('Complete records of requests and stored data');
    expect(wordsOf(correctness) + wordsOf(evidence)).not.toContain('Delivery and handling');
  });

  it('says so when the run ended before its verification, instead of showing no finding', () => {
    const ended = { correctness: undefined };
    const nothing = show(executionOf({ ...ended, checks: [] }));
    const words = 'Not verified: the run ended before the verification.';
    expect(wordsOf(nothing.correctness)).toContain(words);
    expect(wordsOf(nothing.evidence)).toContain(words);

    const cleanup = [checkOf('cleanup.confirmed', { status: 'INCOMPLETE' })];
    const cleaned = show(executionOf({ ...ended, checks: cleanup }));
    expect(wordsOf(cleaned.correctness)).toContain(words);
    expect(wordsOf(cleaned.evidence)).toContain('Other checks');
  });

  it('explains a missing status of an older result', () => {
    const { correctness } = show(executionOf({ correctness: undefined }));

    expect(wordsOf(correctness)).toContain('This older result has no separate status');
    expect(correctness.querySelector('.heading-row kronos-status-indicator')).toBeNull();
  });

  it('explains itself only once in a report with several workloads', () => {
    const { correctness, evidence } = show(executionOf({ checks }), false);

    expect(correctness.querySelector('.intro')).toBeNull();
    expect(evidence.querySelector('.intro')).toBeNull();
    expect(correctness.querySelector('.requirement')).not.toBeNull();
  });
});

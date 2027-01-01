import { TestBed } from '@angular/core/testing';
import { Check } from '~/shared/models/result.model';
import { checkOf } from '~/shared/testing/execution';
import { wordsOf } from '~/shared/testing/text';
import { ReportSection } from '~/features/reports/utils/requirement-groups';
import { RequirementListComponent } from './requirement-list.component';

const CHECKS = [
  checkOf('reservation.unique-space', { status: 'FAIL' }),
  checkOf('reservation.board'),
  checkOf('financial.deposits', { status: 'NOT_APPLICABLE' }),
  checkOf('reconciliation.records', { status: 'INCOMPLETE' }),
  checkOf('reconciliation.something-new'),
];

describe('RequirementListComponent', () => {
  function show(section: ReportSection, checks: Check[] = CHECKS): HTMLElement {
    const fixture = TestBed.createComponent(RequirementListComponent);
    fixture.componentRef.setInput('workload', 'race');
    fixture.componentRef.setInput('section', section);
    fixture.componentRef.setInput('checks', checks);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }
  /** Each row as "title | status | counts | what no check covers". */
  const rows = (element: HTMLElement) =>
    [...element.querySelectorAll('.requirement > summary')].map((summary) =>
      [...summary.children].map(wordsOf).join(' | '),
    );
  const opened = (element: HTMLElement) =>
    [...element.querySelectorAll<HTMLDetailsElement>('.requirement')]
      .filter(({ open }) => open)
      .map(({ id }) => id);

  it('groups the checks by requirement, opens what failed, and says what no check covers', () => {
    const element = show('FUNCTIONAL');

    expect(rows(element)).toEqual([
      'No duplicate parking reservations | ✕Fail | 1 failed',
      'Parking availability on the board | ✓Pass | 1 passed | Not verified: licence plate on the board',
    ]);
    expect(opened(element)).toEqual(['functional-double-booking-race']);
    expect(wordsOf(element.querySelector('.not-tested'))).toBe(
      'Not part of this workload, so not tested: Deposits',
    );
  });

  it('opens missing evidence, and keeps a check that it does not know', () => {
    const element = show('EVIDENCE');

    expect(rows(element)).toContain(
      'Complete records of requests and stored data | ?Incomplete | 1 incomplete',
    );
    expect(rows(element)).toContain('Other checks | ✓Pass | 1 passed');
    expect(opened(element)).toEqual(['evidence-records-race']);
    expect(element.querySelectorAll('kronos-checks-table tbody tr')).toHaveLength(2);
  });

  it('opens nothing and names nothing as untested when everything passed', () => {
    const element = show('FUNCTIONAL', [checkOf('reservation.unique-space')]);

    expect(opened(element)).toEqual([]);
    expect(element.querySelector('.not-tested')).toBeNull();
  });
});

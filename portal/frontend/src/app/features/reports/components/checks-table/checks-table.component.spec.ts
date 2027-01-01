import { TestBed } from '@angular/core/testing';
import { Check } from '~/shared/models/result.model';
import { checkOf } from '~/shared/testing/execution';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { ChecksTableComponent } from './checks-table.component';

describe('ChecksTableComponent', () => {
  function show(checks: Check[], grouped = true): HTMLElement {
    const fixture = TestBed.createComponent(ChecksTableComponent);
    fixture.componentRef.setInput('checks', checks);
    fixture.componentRef.setInput('grouped', grouped);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }
  const broken = (changes: Partial<Check> = {}) =>
    checkOf('reservation.unique-space', {
      status: 'FAIL',
      actual: '81 reservations',
      offenders: ['space 7'],
      offenderCount: 25,
      hint: 'Use a unique constraint',
      ...changes,
    });

  it('shows the proof of a violation, and how much of it the result holds', () => {
    const [, row] = cellsOf(show([broken()], false).querySelector('table'));

    expect(row.slice(0, 3)).toEqual([
      '✕Fail',
      'Rule reservation.unique-space',
      'expected reservation.unique-space',
    ]);
    expect(row[3]).toBe(
      '81 reservations 25 affected: space 7 Only the first 1 are in the result. Hint: Use a unique constraint',
    );
  });

  it('says in a shared report that only its owner sees which records are affected', () => {
    const text = wordsOf(show([broken({ offenders: [], offenderCount: 2 })]));

    expect(text).toContain('2 affected: Only the owner of the report can see which.');
  });

  it('writes counts like the rest of the report, and leaves the IDs of affected users alone', () => {
    const [, load, space] = cellsOf(
      show(
        [
          broken({
            actual: '9100 of 15000 sent',
            offenders: ['seconds 0 to 10: 9100 of 15000 sent'],
          }),
          broken({ actual: '81 reservations', offenders: ['space 7: users 1009, 1061'] }),
        ],
        false,
      ).querySelector('table'),
    );

    expect(load[3]).toContain('9,100 of 15,000 sent 25 affected: seconds 0 to 10: 9,100 of 15,000');
    expect(space[3]).toContain('space 7: users 1009, 1061');
  });

  it('shows no number below zero, and hides no failure for it', () => {
    const text = wordsOf(
      show([
        broken({
          id: 'financial.balance',
          group: 'FINANCIAL',
          expected: 'no less than -1',
          actual: 'lowest balance -1000',
          offenders: ['user u1: closing -1000, below zero'],
          hint: 'Look at -1000',
        }),
      ]),
    );

    expect(text).not.toMatch(/[-−]\d/);
    expect(text).toContain('✕Fail');
    expect(text).toContain('user u1: closing 1000 below zero');
  });
});

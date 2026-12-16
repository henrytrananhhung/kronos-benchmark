import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DecisionListComponent } from '../decision-list/decision-list.component';
import { DecisionRowComponent } from './decision-row.component';

@Component({
  imports: [DecisionListComponent, DecisionRowComponent],
  template: `<kronos-decision-list
    label="Request"
    [columns]="['API field', 'Sample value', 'Value to fill', 'Status']"
  >
    <kronos-decision-row
      name="batch"
      sample='"demo-1"'
      [decided]="decided()"
      [suggestion]="suggestion()"
      reason="because the field is called batch"
      (used)="decided.set('Test batch ID')"
      ><select aria-label="Choice"></select
    ></kronos-decision-row>
  </kronos-decision-list>`,
})
class HostComponent {
  readonly decided = signal<string | null>(null);
  readonly suggestion = signal<string | null>('Test batch ID');
}

describe('DecisionRowComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let element: HTMLElement;
  const row = () => element.querySelector('kronos-decision-row')!;
  const button = (label: string) =>
    element.querySelector<HTMLButtonElement>(`[aria-label="${label}"]`)!;

  beforeEach(() => {
    fixture = TestBed.createComponent(HostComponent);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  it('shows a suggestion without highlighting it, and explains it only on request', () => {
    expect(row().classList).not.toContain('open');
    expect(row().textContent).toContain('Suggested');
    expect(row().textContent).not.toContain('because the field is called batch');

    button('Why Test batch ID?').click();
    fixture.detectChanges();

    expect(row().textContent).toContain('Suggested because the field is called batch.');
  });

  it('confirms a suggestion only when it is accepted', () => {
    expect(row().textContent).not.toContain('Confirmed');

    button('Accept Test batch ID for batch').click();
    fixture.detectChanges();

    expect(row().textContent).toContain('Confirmed');
    expect(element.querySelector('[aria-label="Choice"]')).toBeNull();
  });

  it('highlights a field that needs a choice, and shows the control for it', () => {
    fixture.componentInstance.suggestion.set(null);
    fixture.detectChanges();

    expect(row().classList).toContain('open');
    expect(row().textContent).toContain('Needs your choice');
    expect(element.querySelector('[aria-label="Choice"]')).not.toBeNull();
  });

  it('changes a confirmed value and can go back without losing it', () => {
    fixture.componentInstance.decided.set('Test batch ID');
    fixture.detectChanges();

    button('Change batch').click();
    fixture.detectChanges();
    expect(element.querySelector('[aria-label="Choice"]')).not.toBeNull();
    expect(row().classList).not.toContain('open');

    button('Do not change batch').click();
    fixture.detectChanges();
    expect(row().textContent).toContain('Confirmed');
  });

  it('takes the names of the columns from the list, for small screens', () => {
    const labels = [...row().querySelectorAll('.cell-label')].map((label) => label.textContent);

    expect(labels).toEqual(['Sample value', 'Value to fill']);
    expect(element.querySelector('[role="list"]')!.getAttribute('aria-label')).toBe('Request');
  });
});

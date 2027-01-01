import { ComponentFixture, TestBed } from '@angular/core/testing';
import { RunSummary } from '~/shared/models/run.model';
import { UNKNOWN_OWNER } from '~/features/reports/utils/run-filters';
import { OwnerFilterComponent } from './owner-filter.component';

const ANNA = 'anna@example.org';
const BEN = 'ben@example.org';
const HANNAH = 'hannah@example.org';
const runsOf = (...owners: (string | null)[]) => owners.map((owner) => ({ owner })) as RunSummary[];

describe('OwnerFilterComponent', () => {
  let fixture: ComponentFixture<OwnerFilterComponent>;
  let chosen: string[];

  beforeEach(() => {
    fixture = TestBed.createComponent(OwnerFilterComponent);
    fixture.componentRef.setInput('runs', runsOf(HANNAH, BEN, ANNA, null, BEN));
    fixture.componentRef.setInput('owner', '');
    chosen = [];
    fixture.componentInstance.owner.subscribe((owner) => chosen.push(owner));
    fixture.detectChanges();
  });

  const input = () => (fixture.nativeElement as HTMLElement).querySelector('input')!;
  const options = () => [...document.querySelectorAll<HTMLElement>('mat-option')];
  const offered = () => options().map((option) => option.textContent?.trim());

  function open(): void {
    input().focus();
    input().click();
    fixture.detectChanges();
  }

  function type(text: string): void {
    open();
    input().value = text;
    input().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function press(key: string, keyCode: number): void {
    const event = new KeyboardEvent('keydown', { key, bubbles: true });
    // Material reads only this old property, which the browser of the tests leaves empty.
    Object.defineProperty(event, 'keyCode', { value: keyCode });
    input().dispatchEvent(event);
    fixture.detectChanges();
  }

  function choose(label: string): void {
    options()
      .find((option) => option.textContent?.trim() === label)!
      .click();
    fixture.detectChanges();
  }

  it('starts with all owners, and offers each one once, in order, and "not known" last', () => {
    expect([input().value, input().placeholder]).toEqual(['', 'All owners']);

    open();
    expect(offered()).toEqual(['All owners', ANNA, BEN, HANNAH, 'Owner not known']);
  });

  it('offers nobody of whom no run is in the list', () => {
    fixture.componentRef.setInput('runs', runsOf(ANNA));
    open();

    expect(offered()).toEqual(['All owners', ANNA]);
  });

  it('finds an owner by any part of the address, whatever its case', () => {
    type('ANNA');
    expect(offered()).toEqual([ANNA, HANNAH]);
    expect(chosen).toEqual([]);

    choose(HANNAH);
    expect(chosen).toEqual([HANNAH]);
    expect(input().value).toBe(HANNAH);
  });

  it('takes the first one that fits with the key Enter', async () => {
    type('ben');
    // Material marks the first choice a moment after the list has changed.
    await new Promise((resolve) => setTimeout(resolve));
    press('Enter', 13);

    expect(chosen).toEqual([BEN]);
  });

  it('offers everybody again when it is opened with a chosen owner', () => {
    fixture.componentRef.setInput('owner', BEN);
    open();

    expect(input().value).toBe(BEN);
    expect(offered()).toHaveLength(5);
  });

  it('is for all owners again when it is emptied, or by its first choice', () => {
    fixture.componentRef.setInput('owner', BEN);
    fixture.detectChanges();
    type('');
    expect(chosen).toEqual(['']);

    choose(ANNA);
    open();
    choose('All owners');
    expect(chosen).toEqual(['', ANNA, '']);
    expect(input().value).toBe('');
  });

  it('filters nothing with a text that nobody chose, and shows the owner that counts again', () => {
    fixture.componentRef.setInput('owner', BEN);
    fixture.detectChanges();
    type('nobody');
    expect(offered()).toEqual(['No owner fits']);

    press('Escape', 27);
    expect(input().value).toBe(BEN);
    expect(chosen).toEqual([]);
    expect(options()).toHaveLength(0);
  });

  it('finds the runs whose owner is not known', () => {
    type('not known');
    choose('Owner not known');

    expect(chosen).toEqual([UNKNOWN_OWNER]);
    expect(input().value).toBe('Owner not known');
  });

  it('keeps a chosen owner whose last run is gone', () => {
    fixture.componentRef.setInput('owner', ANNA);
    fixture.componentRef.setInput('runs', runsOf(BEN));
    open();

    expect(input().value).toBe(ANNA);
    expect(offered()).toEqual(['All owners', ANNA, BEN]);
  });
});

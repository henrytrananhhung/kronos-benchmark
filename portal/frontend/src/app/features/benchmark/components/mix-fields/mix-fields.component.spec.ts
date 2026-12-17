import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, FormGroup } from '@angular/forms';
import { MixFieldsComponent, MixForm, totalOfHundred } from './mix-fields.component';

describe('MixFieldsComponent', () => {
  let fixture: ComponentFixture<MixFieldsComponent>;
  let element: HTMLElement;
  let form: MixForm;

  beforeEach(() => {
    const share = (value: number) => new FormControl<number | null>(value);
    form = new FormGroup(
      { reserve: share(70), spaces: share(20), deposit: share(10) },
      totalOfHundred,
    );
    fixture = TestBed.createComponent(MixFieldsComponent);
    fixture.componentRef.setInput('group', form);
    fixture.componentRef.setInput('single', true);
    fixture.detectChanges();
    element = fixture.nativeElement as HTMLElement;
  });

  const texts = (selector: string) =>
    [...element.querySelectorAll(selector)].map((found) => found.textContent!.trim());

  it('names the operations, with the same order and colours as before', () => {
    expect(texts('mat-label')).toEqual(['Reservations', 'Reading spaces', 'Deposits']);
    const bars = [...element.querySelectorAll<HTMLElement>('[aria-hidden="true"] > span')];
    expect(bars.map(({ style }) => [style.width, style.background])).toEqual([
      ['70%', 'rgb(37, 125, 224)'],
      ['20%', 'rgb(244, 114, 48)'],
      ['10%', 'rgb(0, 184, 148)'],
    ]);
  });

  it('offers each operation alone', () => {
    expect(texts('button')).toEqual(['Reservations only', 'Reading spaces only', 'Deposits only']);
    const mixes = [...element.querySelectorAll('button')].map((button) => {
      button.click();
      return form.value;
    });
    expect(mixes).toEqual([
      { reserve: 100, spaces: 0, deposit: 0 },
      { reserve: 0, spaces: 100, deposit: 0 },
      { reserve: 0, spaces: 0, deposit: 100 },
    ]);
  });
});

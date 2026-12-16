import { TestBed } from '@angular/core/testing';
import { PointerFieldComponent } from './pointer-field.component';

describe('PointerFieldComponent', () => {
  function create(pointer: string) {
    const fixture = TestBed.createComponent(PointerFieldComponent);
    fixture.componentRef.setInput('pointer', pointer);
    fixture.componentRef.setInput('label', 'Vehicle ID');
    fixture.componentRef.setInput('fields', [
      { pointer: '/car_id', value: 2001 },
      { pointer: '/balance', value: 100 },
    ]);
    fixture.detectChanges();
    const emitted: string[] = [];
    fixture.componentInstance.pointerChange.subscribe((value) => emitted.push(value));
    const input = (fixture.nativeElement as HTMLElement).querySelector('input')!;
    return { fixture, input, emitted };
  }

  it('shows a field name and not a JSON Pointer', () => {
    expect(create('/window/day').input.value).toBe('window.day');
  });

  it('offers the fields of the sample with their values', async () => {
    const { fixture, input } = create('');
    input.dispatchEvent(new Event('focusin'));
    input.value = 'car';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();

    const options = [...document.querySelectorAll('mat-option')].map(
      (option) => option.textContent,
    );
    expect(options).toHaveLength(1);
    expect(options[0]).toContain('car_id');
    expect(options[0]).toContain('2001');
  });

  it('turns a typed name into a pointer', () => {
    const { input, emitted } = create('');
    input.value = 'window.fee';
    input.dispatchEvent(new Event('change'));

    expect(emitted).toEqual(['/window/fee']);
  });
});

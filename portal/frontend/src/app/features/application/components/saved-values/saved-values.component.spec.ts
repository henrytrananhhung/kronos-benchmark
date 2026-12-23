import { TestBed } from '@angular/core/testing';
import { SavedValuesComponent } from './saved-values.component';

describe('SavedValuesComponent', () => {
  it('lists each field with its place, value and example', () => {
    const fixture = TestBed.createComponent(SavedValuesComponent);
    fixture.componentRef.setInput('caption', 'Values of the request');
    fixture.componentRef.setInput('values', [
      { key: '?lot', name: 'lot', where: 'URL parameter', label: 'Space ID', example: '12' },
      { key: '/car', name: 'car', label: 'Vehicle ID', example: 'v-1' },
    ]);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const rows = [...element.querySelectorAll('tbody tr')].map((row) =>
      [...row.children].map((cell) => cell.textContent?.trim().replace(/\s+/g, ' ')),
    );
    expect(element.querySelector('caption')?.textContent?.trim()).toBe('Values of the request');
    expect(rows).toEqual([
      ['lot · URL parameter', 'Space ID', '12'],
      ['car', 'Vehicle ID', 'v-1'],
    ]);
  });
});

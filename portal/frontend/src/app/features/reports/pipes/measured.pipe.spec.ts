import { TestBed } from '@angular/core/testing';
import { MeasuredPipe } from './measured.pipe';

describe('MeasuredPipe', () => {
  function shown(value: number | null | undefined, digits?: string, unit?: string) {
    return TestBed.runInInjectionContext(() => new MeasuredPipe()).transform(value, digits, unit);
  }

  it('writes a value like the number pipe, and leaves a missing one to the page', () => {
    expect(shown(269_999)).toBe('269,999');
    expect(shown(0)).toBe('0');
    expect(shown(3.25, '1.0-1')).toBe('3.3');
    expect(shown(99.95, '1.2-2', '%')).toBe('99.95%');
    expect(shown(null, '1.0-1', ' ms')).toBeNull();
    expect(shown(undefined)).toBeNull();
  });

  it('never shows a value below zero or one that could not be calculated', () => {
    expect(shown(-2)).toBe('Invalid measurement');
    expect(shown(-0.01, '1.0-1', '%')).toBe('Invalid measurement');
    expect(shown(NaN)).toBe('Invalid measurement');
  });
});

import { count, decimal, whole } from './numbers';

describe('numbers', () => {
  it('groups thousands and shows at most the wanted digits', () => {
    expect(decimal(1_234_567.891_26)).toBe('1,234,567.891');
    expect(decimal(1_234.5, 2)).toBe('1,234.5');
    expect(decimal(12)).toBe('12');
    expect(whole(1_234.5)).toBe('1,235');
  });

  it('counts in words', () => {
    expect([0, 1, 2, 1_200].map((value) => count(value, 'field', 'fields'))).toEqual([
      '0 fields',
      '1 field',
      '2 fields',
      '1,200 fields',
    ]);
  });
});

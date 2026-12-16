import { readValues, showValues } from './allowed-values';

describe('allowed-values', () => {
  it.each([
    ['OK', 'OK'],
    [true, 'true'],
    [5, '5'],
    ['5', '"5"'],
    ['true', '"true"'],
    ['a, b', '"a, b"'],
    ['', '""'],
    [null, 'null'],
    [['BOOKED', 'HELD', 3], 'BOOKED, HELD, 3'],
  ])('shows %j as %s and reads it back', (value, text) => {
    expect(showValues(value)).toBe(text);
    expect(readValues(text)).toEqual(value);
  });

  it('never loses what was typed', () => {
    expect(readValues('{"a":1}')).toBe('{"a":1}');
    expect(readValues('')).toBe('');
  });
});

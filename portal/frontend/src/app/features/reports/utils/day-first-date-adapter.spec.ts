import { TestBed } from '@angular/core/testing';
import { DateAdapter, MAT_DATE_FORMATS } from '@angular/material/core';
import { DayFirstDateAdapter, provideDayFirstDates } from './day-first-date-adapter';

describe('DayFirstDateAdapter', () => {
  let adapter: DayFirstDateAdapter;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideDayFirstDates() });
    adapter = TestBed.inject(DateAdapter) as DayFirstDateAdapter;
  });

  it.each([
    '3/12/2026',
    '03.12.2026',
    '3-12-2026',
    ' 3 Dec 2026 ',
    '3 december 2026',
    '2026-12-03',
  ])('reads "%s" as the third of December, from midnight here', (text) => {
    expect(adapter.parse(text)).toEqual(new Date(2026, 11, 3));
  });

  it.each(['31/02/2026', '12/31/2026', '3/12', '3/12/26', '3 Foo 2026', '0/1/2026', 'yesterday'])(
    'does not guess what "%s" means',
    (text) => {
      expect(adapter.isValid(adapter.parse(text)!)).toBe(false);
    },
  );

  it('has no date for an empty field', () => {
    expect(adapter.parse('  ')).toBeNull();
  });

  it('writes a date as the pages do, and reads it again', () => {
    const format = TestBed.inject(MAT_DATE_FORMATS).display.dateInput as string;
    const text = adapter.format(new Date(2026, 8, 1), format);

    expect(text).toBe('1 Sep 2026');
    expect(adapter.parse(text)).toEqual(new Date(2026, 8, 1));
  });
});

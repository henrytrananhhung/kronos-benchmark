import { formatDate } from '@angular/common';
import { inject, Injectable, LOCALE_ID, Provider } from '@angular/core';
import {
  DateAdapter,
  MAT_DATE_FORMATS,
  MAT_DATE_LOCALE,
  MAT_NATIVE_DATE_FORMATS,
  MatDateFormats,
  NativeDateAdapter,
} from '@angular/material/core';

const MONTHS = [
  'january',
  'february',
  'march',
  'april',
  'may',
  'june',
  'july',
  'august',
  'september',
  'october',
  'november',
  'december',
];

const YEAR_FIRST = /^(?<year>\d{4})-(?<month>\d{1,2})-(?<day>\d{1,2})$/;
const DAY_FIRST = /^(?<day>\d{1,2})[\s./-]+(?<month>\d{1,2}|[a-z]{3,9})[\s./-]+(?<year>\d{4})$/;

function monthOf(text: string): number {
  return /^\d/.test(text) ? Number(text) - 1 : MONTHS.findIndex((month) => month.startsWith(text));
}

/**
 * Dates as the pages write them, "31 Dec 2026", and as people type them: also 31/12/2026, 31.12.2026 and 2026-12-31. The
 * adapter of Material leaves this to the browser, which reads the month first and 2026-12-31 as a moment in UTC.
 */
@Injectable()
export class DayFirstDateAdapter extends NativeDateAdapter {
  private readonly pages = inject(LOCALE_ID);

  override parse(value: unknown): Date | null {
    const text = typeof value === 'string' ? value.trim().toLowerCase() : '';
    if (!text) {
      return null;
    }
    const parts = (YEAR_FIRST.exec(text) ?? DAY_FIRST.exec(text))?.groups;
    if (!parts) {
      return this.invalid();
    }
    const [year, month, day] = [
      Number(parts['year']),
      monthOf(parts['month']),
      Number(parts['day']),
    ];
    const date = new Date(year, month, day);
    // 31 February would otherwise be a day in March.
    const exists =
      date.getFullYear() === year && date.getMonth() === month && date.getDate() === day;
    return exists ? date : this.invalid();
  }

  override format(date: Date, format: object | string): string {
    return typeof format === 'string'
      ? formatDate(date, format, this.pages)
      : super.format(date, format);
  }
}

const FORMATS: MatDateFormats = {
  ...MAT_NATIVE_DATE_FORMATS,
  display: { ...MAT_NATIVE_DATE_FORMATS.display, dateInput: 'd MMM y' },
};

/** For a component with a date picker. The week begins on Monday. */
export function provideDayFirstDates(): Provider[] {
  return [
    { provide: MAT_DATE_LOCALE, useValue: 'en-GB' },
    { provide: MAT_DATE_FORMATS, useValue: FORMATS },
    { provide: DateAdapter, useClass: DayFirstDateAdapter },
  ];
}

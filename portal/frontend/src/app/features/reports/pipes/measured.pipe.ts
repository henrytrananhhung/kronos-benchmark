import { formatNumber } from '@angular/common';
import { inject, LOCALE_ID, Pipe, PipeTransform } from '@angular/core';
import { INVALID_MEASUREMENT } from '~/shared/utils/signed';

/**
 * A count, a time or a share of a result, like the number pipe. None of them can be below zero, so such a value is
 * named as an invalid measurement: neither its sign nor its size would say anything. A unit follows only a real value,
 * and never stands on a line of its own. Words that stand in the place of a number stay as they are.
 */
@Pipe({ name: 'measured' })
export class MeasuredPipe implements PipeTransform {
  private readonly locale = inject(LOCALE_ID);

  transform(value: number, digits?: string, unit?: string): string;
  transform(
    value: number | string | null | undefined,
    digits?: string,
    unit?: string,
  ): string | null;
  transform(value: number | string | null | undefined, digits?: string, unit = ''): string | null {
    if (value === null || value === undefined || typeof value === 'string') {
      return value ?? null;
    }
    return value >= 0
      ? formatNumber(value, this.locale, digits) + unit.replace(' ', '\u00a0')
      : INVALID_MEASUREMENT;
  }
}

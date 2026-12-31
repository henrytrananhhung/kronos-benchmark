/** Shown instead of a value below zero where only a fault of the measurement can explain it, such as a count or a time. */
export const INVALID_MEASUREMENT = 'Invalid measurement';

/**
 * A number with a leading minus in a stored text, with its currency before it or its unit after it. A minus inside a
 * word, a date or a range ("run-12", "2026-12-20", "10-20") is no sign.
 */
const BELOW_ZERO =
  /(^|[\s("'=:,;[→])((?:[$€£]|[A-Z]{3}\s)?)[-−](\d+(?:[.,]\d+)*(?:\s?%|\s?(?:ms|s|MB)\b|\s[A-Z]{3}\b)?)(?![\w-]|[.,]\d)/g;
/** What the worker wrote about open work before it had words for a decrease. */
const PACE =
  /grow by [-−](\d+\.\d)(?: to ([-−]?)(\d+\.\d))? per second, at most (\d+\.\d) are (allowed|proposed)/;

/**
 * A text of a result, with every number below zero in words: "closing -1000" becomes "closing 1000 below zero". Only for
 * reading: the result file and its downloads keep what was recorded.
 */
export function signsInWords(text: string): string {
  return text
    .replace(
      PACE,
      (_, from: string, sign: string, to: string | undefined, limit: string, verb: string) =>
        `${pace(from, sign, to)}, a growth of at most ${limit} is ${verb}`,
    )
    .replace(BELOW_ZERO, '$1$2$3 below zero')
    .replaceAll('below zero, below zero', 'below zero');
}

/** "grew by 8.0 operations per second", "shrank by 3.2 …": a difference as a size and a direction. */
export function changeInWords(difference: number): string {
  const size = Math.abs(difference).toFixed(1);
  if (size === '0.0') {
    return 'stayed about the same';
  }
  return `${difference > 0 ? 'grew' : 'shrank'} by ${size} operations per second`;
}

function pace(from: string, sign: string, to: string | undefined): string {
  if (to === undefined) {
    return from === '0.0' ? 'stay about the same' : `shrink by ${from} per second`;
  }
  return sign
    ? `shrink by ${to} to ${from} per second`
    : `change by between ${from} fewer and ${to} more per second`;
}

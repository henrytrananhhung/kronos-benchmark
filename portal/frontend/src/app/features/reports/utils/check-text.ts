import { whole } from '~/shared/utils/numbers';
import { signsInWords } from '~/shared/utils/signed';

/** A whole number that stands alone. A part of a time, an address, an ID or a decimal does not. */
const COUNT = /(?<![\w.,:/-])\d{4,15}(?![\w:/-]|[.,]\d)/g;
/** "13927 of 15000": both are counts, also in a text with IDs. */
const TWO_COUNTS = /(?<![\w.,:/-])\d+ of \d+(?![\w:/-]|[.,]\d)/g;
/**
 * What older results say about a shortfall of the load, and the words of the worker for it today. k6 drops an iteration when
 * no virtual user is free, and that shows no cause. The configured load is no target that somebody missed.
 */
const SHORTFALL = [
  ['Target not reached: ', 'Workload delivery: '],
  [
    'k6 dropped these iterations, a limit of the load generator.',
    'k6 dropped these iterations, because no virtual user was free. Too few virtual users, a limit of Kronos or slow responses can be the cause: these numbers do not show which.',
  ],
] as const;

/**
 * What a check found, as the report shows it: "268942 of 270000 sent" becomes "268,942 of 270,000 sent", no number has a
 * minus in front of it, and no cause is named that the numbers do not show. Only for reading: the result file and its
 * downloads keep what was recorded.
 */
export function foundText(text: string): string {
  const shown = SHORTFALL.reduce((all, [recorded, words]) => all.replace(recorded, words), text);
  return signsInWords(shown).replace(COUNT, separated);
}

/** The same for something that a check affected. It can name IDs, such as "users 1009, 1061", so less is a count there. */
export function affectedText(text: string): string {
  return signsInWords(text).replace(TWO_COUNTS, (counts) => counts.replace(/\d{4,15}/g, separated));
}

function separated(digits: string): string {
  return whole(+digits);
}

import { GuideSectionId } from '~/shared/utils/guide-sections';
import source from './troubleshooting.json';

interface Problem {
  /** The beginning of the real message of the worker or the portal. */
  message: string;
  cause: string;
  action: string;
  section: GuideSectionId;
}

/*
 * What goes wrong and why, from one file: for the guide, for the hints of a trial, and for the documentation to download,
 * which the backend writes from the same file.
 */

/** Who knows what about a failure. */
export const PLACES: { what: string; kronos: string; logs: string }[] = source.places;

/** What the HTTP status of an answer that fits no case says. The last one is for every other status. */
export const STATUSES: { status: string; ranges: number[][]; hint: string }[] = source.statuses;

export const PROBLEMS = source.groups as { title: string; when: string; entries: Problem[] }[];

/** What to look at first. The application alone knows why it answered so. */
export function hintFor(status: number): string {
  const known = STATUSES.find(({ ranges }) =>
    ranges.some(([first, last]) => first <= status && status <= last),
  );
  return (known ?? STATUSES[STATUSES.length - 1]).hint;
}

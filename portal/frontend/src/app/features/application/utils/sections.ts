import { ValidationIssue } from '../../../shared/models/validation-issue.model';

/** The parts of the visual editor in their order on the page, with the places of the configuration they show. */
export const SECTIONS = [
  { label: 'Connection', places: [] },
  { label: 'Seed', places: ['/seed'] },
  { label: 'Reservation', places: ['/operations/reserve'] },
  { label: 'Parking spaces', places: ['/operations/spaces'] },
  { label: 'Deposit', places: ['/operations/deposit'] },
] as const;

/** The part that shows a place. The connection shows everything that belongs nowhere else. */
export function sectionOf(location: string): number {
  return Math.max(
    0,
    SECTIONS.findIndex((section) =>
      section.places.some((place) => location === place || location.startsWith(place + '/')),
    ),
  );
}

export function issuesOf(section: number, issues: ValidationIssue[]): ValidationIssue[] {
  return issues.filter((issue) => sectionOf(issue.location) === section);
}

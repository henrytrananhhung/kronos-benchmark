import { ApplicationSummary } from '../models/application.model';

/** A saved and complete application for tests. */
export function summaryOf(changes: Partial<ApplicationSummary> = {}): ApplicationSummary {
  return {
    id: 'team-x',
    name: 'Team X',
    baseUrl: 'http://team-x',
    updatedAt: '2026-12-16T10:00:00Z',
    valid: true,
    keyNeeded: true,
    keySaved: true,
    issues: [],
    lastRuns: [],
    ...changes,
  };
}

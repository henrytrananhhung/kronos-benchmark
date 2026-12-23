import { ApplicationSummary } from '../models/application.model';

/** A saved and complete application for tests. */
export function summaryOf(changes: Partial<ApplicationSummary> = {}): ApplicationSummary {
  return {
    id: 'team-x',
    name: 'Team X',
    baseUrl: 'http://team-x',
    updatedAt: '2026-12-16T10:00:00Z',
    revision: 'rev-1',
    owner: 'local',
    target: { origin: 'http://team-x', status: 'NOT_NEEDED', approvedBy: null, approvedAt: null },
    valid: true,
    keyNeeded: true,
    keySaved: true,
    issues: [],
    lastRuns: [],
    managed: true,
    role: 'OWNER',
    sharing: { grants: [], everyone: null, excluded: [] },
    monitoring: null,
    ...changes,
  };
}

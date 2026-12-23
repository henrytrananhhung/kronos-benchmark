import { count } from '../utils/numbers';
import { MonitoringStatus } from './monitoring.model';
import { Preset, Verdict } from './run.model';
import { ValidationIssue } from './validation-issue.model';

export interface ApplicationSummary {
  id: string;
  name: string;
  baseUrl: string;
  updatedAt: string;
  /** Names the saved text. A change is saved only when nothing else was saved since. */
  revision: string;
  /** Who created the application, or null when that is not known. */
  owner: string | null;
  target: Target;
  /** Whether a benchmark can start with the configuration. */
  valid: boolean;
  /** Whether Seed, Audit and Cleanup need a management key. False only after the explicit choice of None. */
  keyNeeded: boolean;
  /** Whether a management key is saved for the current address. The key itself is never sent to the browser. */
  keySaved: boolean;
  /** What is missing or wrong in the configuration. */
  issues: ValidationIssue[];
  /** The last finished run of each preset that this person may open. */
  lastRuns: LastRun[];
  /**
   * Whether this person may change and delete it, its key and who may use it: the owner and administrators. False for
   * runners and viewers.
   */
  managed: boolean;
  /** This person's role on the application and all its runs. Older answers lack it. */
  role?: ApplicationRole | null;
  /** Who else may use it. Only for those who manage it; null otherwise. */
  sharing: Sharing | null;
  /** Only for those who manage it, and only where this Kronos can read from Google Cloud; null otherwise. */
  monitoring: MonitoringStatus | null;
}

/**
 * What a person may do with an application and all its runs, past and future. VIEWER reads; RUNNER also starts runs and
 * controls its own; OWNER and ADMIN manage. The backend decides every right; this only labels it.
 */
export type ApplicationRole = 'VIEWER' | 'RUNNER' | 'OWNER' | 'ADMIN';

/** The roles that an owner can give. */
export type GrantableRole = 'VIEWER' | 'RUNNER';

/** A registered participant with a role of their own. */
export interface Grant {
  email: string;
  role: GrantableRole;
  grantedAt: string;
  /** Null for a grant from before roles existed. */
  grantedBy: string | null;
}

/** The role of every registered participant, including those registered later. */
export interface Everyone {
  role: GrantableRole;
  grantedAt: string;
  grantedBy: string;
}

/** Somebody whose access the owner ended while the application was shared with all participants. */
export interface Exclusion {
  email: string;
  excludedAt: string;
  excludedBy: string;
}

export interface Sharing {
  grants: Grant[];
  everyone: Everyone | null;
  excluded: Exclusion[];
}

/** Who may use an application besides its owner, and who could get a role of their own. */
export interface ApplicationAccess extends Sharing {
  /** Registered participants without a role of their own. */
  candidates: string[];
}

/** Whether somebody else owns the application, and this person only runs or reads it. Older answers count as managed. */
export function sharedWithMe(application: ApplicationSummary): boolean {
  return application.managed === false;
}

/** Whether this person may only read the application and its reports, and start nothing. */
export function viewOnly(application: ApplicationSummary): boolean {
  return application.role === 'VIEWER';
}

/** "Shared with 2 people and all participants", or null when nobody else has a role. */
export function sharingSummary(sharing: Sharing | null): string | null {
  const people = sharing?.grants.length ?? 0;
  const parts = [];
  if (people > 0) {
    parts.push(count(people, 'person', 'people'));
  }
  if (sharing?.everyone) {
    parts.push('all participants');
  }
  return parts.length === 0 ? null : `Shared with ${parts.join(' and ')}`;
}

/**
 * Whether load may go to the destination of an application. Approval is needed only in a shared deployment. NOT_ALLOWED:
 * the address can never be approved there.
 */
export type TargetStatus = 'NOT_NEEDED' | 'NO_ADDRESS' | 'NOT_ALLOWED' | 'WAITING' | 'APPROVED';

export interface Target {
  /** Scheme, host and port of the base URL. */
  origin: string | null;
  status: TargetStatus;
  approvedBy: string | null;
  approvedAt: string | null;
}

/**
 * Why the destination of an application prevents a benchmark, or null.
 *
 * @param administrator whether the person who reads it can approve targets
 */
export function targetObstacle(
  { target }: ApplicationSummary,
  administrator = false,
): string | null {
  switch (target.status) {
    case 'WAITING':
      return administrator
        ? `${target.origin} is not approved yet. Approve it under My App, in the list of applications, before Kronos sends load to it.`
        : `An administrator has to approve ${target.origin} once before Kronos sends load to it.`;
    case 'NOT_ALLOWED':
      return 'Kronos sends load only to https:// addresses on port 443. Change the base URL under My App.';
    default:
      return null;
  }
}

/** Whether nothing about the management key prevents a run: it is saved, or none is needed. */
export function keyReady({ keyNeeded, keySaved }: ApplicationSummary): boolean {
  return keySaved || !keyNeeded;
}

export interface LastRun {
  runId: string;
  preset: Preset;
  requestedAt: string;
  verdict: Verdict;
  /** Whether the configuration or the management key has changed since. */
  outdated: boolean;
}

export interface SavedApplication {
  summary: ApplicationSummary;
  /** JSON text, exactly as it was saved. Null for somebody whom the owner only lets run the application. */
  configuration: string | null;
}

export interface ExampleConfiguration {
  id: string;
  name: string;
  configuration: string;
  seedResponse: string;
}

/** One call to a Seed, Audit or Cleanup API with a correct answer. All bodies are JSON text. */
export interface IntegrationExample {
  call: 'seed' | 'audit' | 'cleanup';
  section: string | null;
  /** The special case that the answer shows, such as "no-login", or null. */
  variant: string | null;
  path: string;
  request: string;
  answer: string;
  /** The answer with every user and space when `answer` is shortened, or else null. */
  completeAnswer: string | null;
}

/** How a demo application answers. */
export type DemoMode = 'SYNCHRONOUS' | 'ASYNCHRONOUS' | 'HYBRID';

export interface DemoAvailability {
  available: boolean;
  modes: {
    mode: DemoMode;
    /** The application ID of this demo. */
    id: string;
    /** How to start its application, or null when it always runs. */
    startCommand: string | null;
  }[];
}

import { Preset, Verdict } from './run.model';
import { ValidationIssue } from './validation-issue.model';

export interface ApplicationSummary {
  id: string;
  name: string;
  baseUrl: string;
  updatedAt: string;
  /** Whether a benchmark can start with the configuration. */
  valid: boolean;
  /** Whether Seed, Audit and Cleanup need a management key. False only after the explicit choice of None. */
  keyNeeded: boolean;
  /** Whether a management key is saved for the current address. The key itself is never sent to the browser. */
  keySaved: boolean;
  /** What is missing or wrong in the configuration. */
  issues: ValidationIssue[];
  /** The last finished run of each preset. */
  lastRuns: LastRun[];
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
  /** JSON text, exactly as it was saved. */
  configuration: string;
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

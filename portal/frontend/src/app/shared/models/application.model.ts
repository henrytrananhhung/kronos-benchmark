import { Preset, Verdict } from './run.model';
import { ValidationIssue } from './validation-issue.model';

export interface ApplicationSummary {
  id: string;
  name: string;
  baseUrl: string;
  updatedAt: string;
  /** Whether a benchmark can start with the configuration. */
  valid: boolean;
  /** Whether a management key is saved for the current address. The key itself is never sent to the browser. */
  keySaved: boolean;
  /** What is missing or wrong in the configuration. */
  issues: ValidationIssue[];
  /** The last finished run of each preset. */
  lastRuns: LastRun[];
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

/** One call to a Seed, Audit or Cleanup API with a correct answer. Both bodies are JSON text. */
export interface IntegrationExample {
  call: 'seed' | 'audit' | 'cleanup';
  section: string | null;
  path: string;
  request: string;
  answer: string;
}

export interface DemoAvailability {
  available: boolean;
  id: string;
}

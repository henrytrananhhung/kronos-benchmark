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
}

export interface SavedApplication {
  summary: ApplicationSummary;
  /** JSON text, exactly as it was saved. */
  configuration: string;
  issues: ValidationIssue[];
}

export interface ExampleConfiguration {
  id: string;
  name: string;
  configuration: string;
  seedResponse: string;
}

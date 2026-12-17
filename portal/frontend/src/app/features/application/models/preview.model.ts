import { OperationName } from '../../../shared/models/operations';
import { ValidationIssue } from '../../../shared/models/validation-issue.model';

/** A value that a template may use. The sample is JSON text, because a browser would round large numbers. */
export interface PreviewVariable {
  name: string;
  sample: string | null;
}

/** One request as the benchmark would send it, or the reason why there is none. */
export interface RequestPreview {
  method: string;
  url: string | null;
  headers: Record<string, string>;
  body: string | null;
  variables: PreviewVariable[];
  problem: string | null;
}

export interface NormalizedSeed {
  user: string | null;
  space: string | null;
  booking: string | null;
  problem: string | null;
}

export type ManagementCall = 'seed' | 'audit' | 'cleanup';

export interface ConfigurationPreview {
  issues: ValidationIssue[];
  /** Empty while the structure of the configuration is wrong. */
  management: Partial<Record<ManagementCall, RequestPreview>>;
  normalized: NormalizedSeed | null;
  operations: Partial<Record<OperationName, RequestPreview>>;
}

/** A finding of the backend about a configuration. */
export interface ValidationIssue {
  severity: 'ERROR' | 'WARNING';
  /** JSON Pointer to the place in the configuration. */
  location: string;
  message: string;
  hint: string | null;
  /** JSON Pointer to a required part that is not there yet, or null when something is there but wrong. */
  missing: string | null;
}

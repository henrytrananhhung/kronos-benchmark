/** A finding of the backend about a configuration. */
export interface ValidationIssue {
  severity: 'ERROR' | 'WARNING';
  /** JSON Pointer to the place in the configuration. */
  location: string;
  message: string;
  hint: string | null;
}

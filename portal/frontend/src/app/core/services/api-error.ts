import { HttpErrorResponse } from '@angular/common/http';
import { ValidationIssue } from '../../shared/models/validation-issue.model';

/** Why a call to the portal failed, in words for the user. */
export interface ApiError {
  code: string;
  message: string;
  issues: ValidationIssue[];
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return problem(
        'NO_PORTAL',
        'The portal does not answer. Check that its container is running.',
      );
    }
    const body = error.error as Partial<ApiError> | null;
    if (body && typeof body.message === 'string' && typeof body.code === 'string') {
      return { code: body.code, message: body.message, issues: body.issues ?? [] };
    }
    if (error.status === 401) {
      // Identity-Aware Proxy answers this itself when the Google sign-in has ended.
      return problem(
        'SIGNED_OUT',
        'Your Google sign-in has ended. Reload the page to sign in again.',
      );
    }
    return problem('HTTP', `The portal answered with an error (HTTP ${error.status}).`);
  }
  return problem('UNKNOWN', 'Something went wrong in the browser. Reload the page and try again.');
}

function problem(code: string, message: string): ApiError {
  return { code, message, issues: [] };
}

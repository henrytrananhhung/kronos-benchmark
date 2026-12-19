import { HttpErrorResponse } from '@angular/common/http';
import { toApiError } from './api-error';

describe('toApiError', () => {
  it('uses the explanation of the backend', () => {
    const issue = { severity: 'ERROR', location: '/money', message: 'm', hint: null };
    const error = new HttpErrorResponse({
      status: 422,
      error: { code: 'INVALID_CONFIGURATION', message: 'Not saved', issues: [issue] },
    });

    expect(toApiError(error)).toEqual({
      code: 'INVALID_CONFIGURATION',
      message: 'Not saved',
      issues: [issue],
    });
  });

  it('explains a missing portal and unknown answers', () => {
    expect(toApiError(new HttpErrorResponse({ status: 0 })).message).toContain('does not answer');
    expect(toApiError(new HttpErrorResponse({ status: 502, error: '<html>' })).message).toContain(
      'HTTP 502',
    );
  });

  it('asks to sign in again when Identity-Aware Proxy refuses an ended sign-in', () => {
    const error = toApiError(new HttpErrorResponse({ status: 401, error: 'Unauthorized' }));

    expect(error.code).toBe('SIGNED_OUT');
    expect(error.message).toContain('Reload the page');
  });

  it('keeps the explanation of the portal for sign-in problems', () => {
    const error = new HttpErrorResponse({
      status: 403,
      error: { code: 'NOT_REGISTERED', message: 'a@b.c is not registered', issues: [] },
    });

    expect(toApiError(error).code).toBe('NOT_REGISTERED');
  });
});

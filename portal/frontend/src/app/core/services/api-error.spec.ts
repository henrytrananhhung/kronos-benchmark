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
});

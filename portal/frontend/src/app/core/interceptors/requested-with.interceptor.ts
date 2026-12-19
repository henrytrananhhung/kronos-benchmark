import { HttpInterceptorFn } from '@angular/common/http';

/**
 * Marks calls of the portal's API as made by the page. When the Google sign-in has ended, Identity-Aware Proxy then
 * answers 401 instead of a redirect to the sign-in page, which a page cannot follow. Locally the header changes nothing.
 */
export const requestedWithInterceptor: HttpInterceptorFn = (request, next) =>
  request.url.startsWith('/api/')
    ? next(request.clone({ setHeaders: { 'X-Requested-With': 'XMLHttpRequest' } }))
    : next(request);

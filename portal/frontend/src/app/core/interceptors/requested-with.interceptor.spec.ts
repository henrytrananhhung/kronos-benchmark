import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { requestedWithInterceptor } from './requested-with.interceptor';

describe('requestedWithInterceptor', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([requestedWithInterceptor])),
        provideHttpClientTesting(),
      ],
    }),
  );

  it('marks calls of the API, and only those', () => {
    const http = TestBed.inject(HttpClient);
    const backend = TestBed.inject(HttpTestingController);

    http.get('/api/me').subscribe();
    http.get('/assets/x.json').subscribe();

    expect(backend.expectOne('/api/me').request.headers.get('X-Requested-With')).toBe(
      'XMLHttpRequest',
    );
    expect(backend.expectOne('/assets/x.json').request.headers.has('X-Requested-With')).toBe(false);
  });
});

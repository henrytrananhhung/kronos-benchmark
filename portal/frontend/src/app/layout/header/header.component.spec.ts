import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HeaderComponent } from './header.component';

describe('HeaderComponent', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  function render(answer: (request: ReturnType<HttpTestingController['expectOne']>) => void) {
    const fixture = TestBed.createComponent(HeaderComponent);
    fixture.detectChanges();
    answer(backend.expectOne('/api/me'));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows no account without login', () => {
    const page = render((request) => request.flush({ email: 'local', admin: true, mode: 'LOCAL' }));

    expect(page.querySelector('[data-testid="account"]')).toBeNull();
    expect(page.textContent).not.toContain('Sign out');
  });

  it('shows the signed-in Google account in the cloud', () => {
    const page = render((request) =>
      request.flush({ email: 'admin@example.com', admin: true, mode: 'IAP' }),
    );

    expect(page.querySelector('[data-testid="account"]')?.textContent).toContain(
      'admin@example.com',
    );
    expect(page.textContent).toContain('Sign out');
  });

  it('opens the Integration Guide in a new tab, so that the page keeps what is not saved', () => {
    const page = render((request) => request.flush({ email: 'local', admin: true, mode: 'LOCAL' }));
    const link = page.querySelector<HTMLAnchorElement>('a.guide')!;

    expect(link.getAttribute('href')).toBe('/my-app/guide');
    expect(link.target).toBe('_blank');
  });

  it('explains why an account cannot use Kronos', () => {
    const page = render((request) =>
      request.flush(
        { code: 'NOT_REGISTERED', message: 'x@example.com is not registered', issues: [] },
        { status: 403, statusText: 'Forbidden' },
      ),
    );

    expect(page.querySelector('[data-testid="sign-in-problem"]')?.textContent).toContain(
      'x@example.com is not registered',
    );
  });

  it('asks to sign in again when the sign-in has ended', () => {
    const page = render((request) =>
      request.flush('Unauthorized', { status: 401, statusText: 'Unauthorized' }),
    );

    expect(page.querySelector('[data-testid="sign-in-problem"]')?.textContent).toContain(
      'Reload the page',
    );
  });
});

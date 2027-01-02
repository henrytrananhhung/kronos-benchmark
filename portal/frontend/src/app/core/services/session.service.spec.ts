import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Session } from '~/shared/models/session.model';
import { SessionService } from './session.service';

const ADMIN: Session = { email: 'admin@example.com', admin: true, mode: 'IAP' };

describe('SessionService', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  const current = () =>
    TestBed.runInInjectionContext(() => TestBed.inject(SessionService).current());

  it('asks once for all parts of the page', () => {
    const first = current();
    const second = current();

    expect(first()).toBeUndefined();
    backend.expectOne('/api/me').flush(ADMIN);

    expect(first()).toEqual(ADMIN);
    expect(second()).toEqual(ADMIN);
    expect(current()()).toEqual(ADMIN);
    backend.verify();
  });

  it('knows nobody after a failed question, and the next part of the page asks again', () => {
    const first = current();
    backend.expectOne('/api/me').flush('Unauthorized', { status: 401, statusText: 'Unauthorized' });
    expect(first()).toBeNull();

    const later = current();
    backend.expectOne('/api/me').flush(ADMIN);
    expect(later()).toEqual(ADMIN);
  });

  it('asks anew on request, because somebody else can have signed in since', () => {
    const asked: string[] = [];
    const ask = () =>
      TestBed.inject(SessionService)
        .ask()
        .subscribe(({ email }) => asked.push(email));
    current();
    backend.expectOne('/api/me').flush(ADMIN);

    ask();
    backend.expectOne('/api/me').flush(ADMIN);
    ask();
    backend.expectOne('/api/me').flush({ ...ADMIN, email: 'ben@example.com' });

    expect(asked).toEqual([ADMIN.email, 'ben@example.com']);
  });
});

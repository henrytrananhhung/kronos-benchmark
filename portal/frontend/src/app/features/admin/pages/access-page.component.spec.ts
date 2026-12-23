import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AdminAccess } from '../models/admin.model';
import { AccessPageComponent } from './access-page.component';

const URL = '/api/admin/access';
const READ = '2026-12-23T10:00:00Z';

const PAGE: AdminAccess = {
  mode: 'IAP',
  admins: ['anna@x.com'],
  policy: {
    readAt: READ,
    freshness: 'FRESH',
    changesEnabled: true,
    domains: ['x.com'],
    outside: [],
    otherRoles: [],
  },
  participants: [
    { email: 'ben@x.com', status: 'GRANTED' },
    { email: 'carl@x.com', status: 'GRANTED', addedAt: READ },
    { email: 'dora@x.com', status: 'REMOVING' },
  ],
  pending: [],
  recent: [],
  mayChange: true,
};

describe('AccessPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<AccessPageComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  function open(page: AdminAccess): void {
    fixture = TestBed.createComponent(AccessPageComponent);
    element = fixture.nativeElement as HTMLElement;
    http.expectOne(URL).flush(page);
    fixture.detectChanges();
  }

  const text = () => element.textContent ?? '';

  function button(start: string): HTMLButtonElement {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find((candidate) =>
      candidate.textContent?.trim().startsWith(start),
    )!;
  }

  function type(selector: string, value: string): void {
    const field = element.querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function checkbox(email: string): HTMLInputElement {
    return element.querySelector<HTMLInputElement>(`input[aria-label="Select ${email}"]`)!;
  }

  it('says that participants exist only behind Identity-Aware Proxy', () => {
    open({
      mode: 'LOCAL',
      admins: [],
      participants: [],
      pending: [],
      recent: [],
      mayChange: false,
      whyNot: 'Participants exist only in the cloud, behind Identity-Aware Proxy.',
    });

    expect(text()).toContain('Participants exist only in the cloud');
    expect(element.querySelector('textarea')).toBeNull();
  });

  it('lists administrators apart from participants, with the state of each person', () => {
    open(PAGE);

    expect(element.querySelector('[aria-label="Administrators"]')?.textContent).toContain(
      'anna@x.com',
    );
    const people = element.querySelector('[aria-label="Participants"]')!.textContent!;
    expect(people).not.toContain('anna@x.com');
    expect(people).toContain('ben@x.com');
    expect(people).toContain('Granted; IAP can take 2 to 7 minutes or more');
    expect(people).toContain('Being removed; Kronos refuses this person already');
    expect(text()).toContain('Accounts of x.com can be participants');
    expect(text()).toContain('current');
    expect(checkbox('dora@x.com').disabled).toBe(true);
  });

  it('finds people by part of the address', () => {
    open(PAGE);
    type('input[matInput]', 'CARL');

    const people = element.querySelector('[aria-label="Participants"]')!.textContent!;
    expect(people).toContain('carl@x.com');
    expect(people).not.toContain('ben@x.com');

    type('input[matInput]', 'nobody');
    expect(text()).toContain('Nobody matches the search.');
  });

  it('adds several people at once and follows the change until the monitor answers', () => {
    vi.useFakeTimers();
    open(PAGE);
    type('textarea', 'eve@x.com, fay@x.com\ngus@x.com;  ');
    expect(button('Add').textContent).toContain('Add 3');

    button('Add').click();
    const change = http.expectOne({ method: 'POST', url: '/api/admin/access/changes' });
    expect(change.request.body).toEqual({
      add: ['eve@x.com', 'fay@x.com', 'gus@x.com'],
      remove: [],
    });
    change.flush({ id: 'c1' });
    const pending = {
      ...PAGE,
      pending: [
        {
          id: 'c1',
          actor: 'anna@x.com',
          requestedAt: READ,
          add: ['eve@x.com', 'fay@x.com', 'gus@x.com'],
          remove: [],
        },
      ],
    };
    http.expectOne(URL).flush(pending);
    fixture.detectChanges();
    expect(text()).toContain('Waiting for the monitor');
    expect(element.querySelector('textarea')!.value).toBe('');

    vi.advanceTimersByTime(3_000);
    http.expectOne(URL).flush(pending);
    vi.advanceTimersByTime(3_000);
    http.expectOne(URL).flush({
      ...PAGE,
      recent: [
        {
          id: 'c1',
          finishedAt: READ,
          outcomes: [
            { email: 'eve@x.com', kind: 'ADDED' },
            { email: 'fay@x.com', kind: 'ALREADY_PRESENT' },
            { email: 'gus@x.com', kind: 'REFUSED', reason: 'User gus@x.com does not exist.' },
          ],
        },
      ],
    });
    fixture.detectChanges();

    expect(text()).not.toContain('Waiting for the monitor');
    expect(text()).toContain('User gus@x.com does not exist.');
    vi.advanceTimersByTime(10_000);
    http.expectNone(URL);
  });

  it('removes the selected people', () => {
    open(PAGE);
    expect(button('Remove selected').disabled).toBe(true);
    checkbox('ben@x.com').click();
    checkbox('carl@x.com').click();
    fixture.detectChanges();
    expect(button('Remove selected').textContent).toContain('(2)');

    button('Remove selected').click();
    const change = http.expectOne({ method: 'POST', url: '/api/admin/access/changes' });
    expect(change.request.body).toEqual({ add: [], remove: ['ben@x.com', 'carl@x.com'] });
    change.flush({ id: 'c2' });
    http.expectOne(URL).flush(PAGE);
    fixture.detectChanges();
    expect(button('Remove selected').textContent).toContain('(0)');
  });

  it('offers no change while the policy is too old, and says why', () => {
    open({
      ...PAGE,
      policy: { ...PAGE.policy!, freshness: 'STALE' },
      mayChange: false,
      whyNot: 'The monitor last read the IAP policy more than 5 minutes ago.',
    });
    type('textarea', 'eve@x.com');

    expect(text()).toContain('older than 5 minutes');
    expect(text()).toContain('more than 5 minutes ago');
    expect(button('Add').disabled).toBe(true);
    expect(checkbox('ben@x.com').disabled).toBe(true);
  });

  it('says before the switch that participants still come from access.json, and offers no change', () => {
    open({
      ...PAGE,
      source: 'ACCESS_FILE',
      mayChange: false,
      whyNot:
        'Participants still come from access.json. The monitor read the same participants from Google Cloud.',
    });

    expect(text()).toContain('Before the switch to the IAP policy');
    expect(text()).toContain('read the same participants');
    expect(button('Add').disabled).toBe(true);
  });

  it('warns about changes and roles outside Kronos, and lists who it does not admit', () => {
    open({
      ...PAGE,
      policy: {
        ...PAGE.policy!,
        outside: ['group:team@x.com', 'user:zed@y.com'],
        otherRoles: ['roles/iap.admin'],
        changedOutsideAt: READ,
      },
    });

    expect(text()).toContain('Changed outside Kronos');
    expect(text()).toContain('roles/iap.admin');
    expect(element.querySelector('[aria-label="Granted outside Kronos"]')?.textContent).toContain(
      'group:team@x.com',
    );
  });

  it('shows the reason when the backend refuses a change', () => {
    open(PAGE);
    type('textarea', 'eve@x.com');
    button('Add').click();
    http
      .expectOne({ method: 'POST', url: '/api/admin/access/changes' })
      .flush(
        { code: 'ACCESS_STATE_STALE', message: 'The participant list is too old.', issues: [] },
        { status: 503, statusText: 'Service Unavailable' },
      );
    fixture.detectChanges();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'The participant list is too old.',
    );
    expect(button('Add').disabled).toBe(false);
  });
});

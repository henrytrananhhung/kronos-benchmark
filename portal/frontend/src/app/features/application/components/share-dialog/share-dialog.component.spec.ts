import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { summaryOf } from '../../../../shared/testing/application-summary';
import { ShareDialogComponent } from './share-dialog.component';

describe('ShareDialogComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ShareDialogComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: summaryOf({ baseUrl: 'https://team-x' }) },
        { provide: MatDialogRef, useValue: { close: () => undefined } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ShareDialogComponent);
    element = fixture.nativeElement as HTMLElement;
  });

  function button(text: string): HTMLButtonElement {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (candidate) =>
        candidate.textContent?.trim() === text || candidate.getAttribute('aria-label') === text,
    )!;
  }

  const NOBODY = { grants: [], everyone: null, excluded: [] };
  const AT = '2026-12-20T10:00:00Z';

  function component(): {
    chosen: { set(value: string[]): void };
    role: { set(value: string): void };
    shareWithEveryone(role: string | null): void;
    changeRole(email: string, role: string): void;
  } {
    return fixture.componentInstance as never;
  }

  it('says what each role allows, lists who has one, and removes one person', () => {
    http.expectOne('/api/applications/team-x/access').flush({
      ...NOBODY,
      grants: [{ email: 'ben@x', role: 'RUNNER', grantedAt: AT, grantedBy: 'anna@x' }],
      candidates: ['carl@x'],
    });
    fixture.detectChanges();

    const text = element.textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('Viewer');
    expect(text).toContain('Starts nothing');
    expect(text).toContain('stops and cleans up only the runs this person started');
    expect(text).toContain('Neither can see, change or export the setup');
    expect(text).toContain('ben@x');
    expect(text).toContain('Runs they started that are waiting, running or still have test data');

    button('Remove the access of ben@x').click();
    http
      .expectOne({ method: 'DELETE', url: '/api/applications/team-x/access/ben%40x' })
      .flush({ ...NOBODY, candidates: ['ben@x', 'carl@x'] });
    fixture.detectChanges();
    expect(element.textContent).toContain('Nobody has a role of their own');
  });

  it('gives the chosen role to several registered participants at once', () => {
    http
      .expectOne('/api/applications/team-x/access')
      .flush({ ...NOBODY, candidates: ['carl@x', 'dora@x'] });
    fixture.detectChanges();
    expect(button('Give role').disabled).toBe(true);

    component().chosen.set(['carl@x', 'dora@x']);
    component().role.set('RUNNER');
    fixture.detectChanges();
    button('Give role').click();
    const request = http.expectOne({ method: 'POST', url: '/api/applications/team-x/access' });
    expect(request.request.body).toEqual({ emails: ['carl@x', 'dora@x'], role: 'RUNNER' });
    request.flush({
      ...NOBODY,
      grants: [
        { email: 'carl@x', role: 'RUNNER', grantedAt: AT, grantedBy: 'anna@x' },
        { email: 'dora@x', role: 'RUNNER', grantedAt: AT, grantedBy: 'anna@x' },
      ],
      candidates: [],
    });
    fixture.detectChanges();
    expect(element.textContent).toContain('dora@x');
    expect(element.textContent).toContain('No other registered participant can be added');
  });

  it('changes the role of one person', () => {
    http.expectOne('/api/applications/team-x/access').flush({
      ...NOBODY,
      grants: [{ email: 'ben@x', role: 'RUNNER', grantedAt: AT, grantedBy: null }],
      candidates: [],
    });
    fixture.detectChanges();

    component().changeRole('ben@x', 'VIEWER');
    const request = http.expectOne({
      method: 'PUT',
      url: '/api/applications/team-x/access/ben%40x',
    });
    expect(request.request.body).toEqual({ role: 'VIEWER' });
  });

  it('gives the role selector of each person a name of its own for screen readers', () => {
    http.expectOne('/api/applications/team-x/access').flush({
      ...NOBODY,
      grants: [
        { email: 'ben@x', role: 'RUNNER', grantedAt: AT, grantedBy: 'anna@x' },
        { email: 'carl@x', role: 'VIEWER', grantedAt: AT, grantedBy: 'anna@x' },
      ],
      candidates: [],
    });
    fixture.detectChanges();

    const selectors = [
      ...element.querySelectorAll<HTMLElement>('ul[aria-label="People with a role"] mat-select'),
    ];
    expect(selectors.map((selector) => selector.getAttribute('aria-label'))).toEqual([
      'Role of ben@x',
      'Role of carl@x',
    ]);
    // Material would otherwise name every selector by the shared visible label "Role".
    expect(selectors.every((selector) => !selector.hasAttribute('aria-labelledby'))).toBe(true);
  });

  it('shares with all participants, shows the exclusions, and ends the sharing', () => {
    http.expectOne('/api/applications/team-x/access').flush({ ...NOBODY, candidates: [] });
    fixture.detectChanges();

    component().shareWithEveryone('VIEWER');
    const request = http.expectOne({ method: 'PUT', url: '/api/applications/team-x/access-all' });
    expect(request.request.body).toEqual({ role: 'VIEWER' });
    request.flush({
      grants: [],
      everyone: { role: 'VIEWER', grantedAt: AT, grantedBy: 'anna@x' },
      excluded: [{ email: 'eve@x', excludedAt: AT, excludedBy: 'anna@x' }],
      candidates: [],
    });
    fixture.detectChanges();
    expect(element.textContent).toContain('also for participants registered later');
    expect(element.textContent).toContain('Excluded from all participants');
    expect(element.textContent).toContain('eve@x');

    component().shareWithEveryone(null);
    http
      .expectOne({ method: 'DELETE', url: '/api/applications/team-x/access-all' })
      .flush({ ...NOBODY, candidates: [] });
    fixture.detectChanges();
    expect(element.textContent).not.toContain('also for participants registered later');
  });

  it('shows a refusal of the backend', () => {
    http
      .expectOne('/api/applications/team-x/access')
      .flush(
        { code: 'FORBIDDEN', message: 'Only the owner', issues: [] },
        { status: 403, statusText: 'Forbidden' },
      );
    fixture.detectChanges();
    expect(element.textContent).toContain('Only the owner');
  });
});

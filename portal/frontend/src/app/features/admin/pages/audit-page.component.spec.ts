import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuditPageComponent } from './audit-page.component';

describe('AuditPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<AuditPageComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AuditPageComponent);
    element = fixture.nativeElement as HTMLElement;
  });

  afterEach(() => http.verify());

  it('shows the last 30 days, newest first, from the portal and the monitor', () => {
    http.expectOne('/api/admin/audit?days=30').flush([
      {
        at: '2026-12-23T10:05:00Z',
        source: 'MONITOR',
        actor: 'anna@x',
        action: 'PARTICIPANT_ADDED',
        subject: 'ben@x',
      },
      {
        at: '2026-12-23T10:00:00Z',
        source: 'PORTAL',
        actor: 'owner@x',
        action: 'ROLE_GRANTED',
        applicationId: 'team-x',
        subject: 'carl@x',
        detail: 'VIEWER',
      },
    ]);
    fixture.detectChanges();

    const rows = [...element.querySelectorAll('tbody tr')].map((row) =>
      [...row.querySelectorAll('td')].map((cell) => cell.textContent?.trim()),
    );
    expect(rows[0].slice(1)).toEqual(['Monitor', 'anna@x', 'PARTICIPANT_ADDED', '', 'ben@x', '']);
    expect(rows[1].slice(1)).toEqual([
      'Portal',
      'owner@x',
      'ROLE_GRANTED',
      'team-x',
      'carl@x',
      'VIEWER',
    ]);
  });

  it('filters by person and action', () => {
    http.expectOne('/api/admin/audit?days=30').flush([]);
    fixture.detectChanges();
    expect(element.textContent).toContain('Nothing in this period.');

    const [who, action] = [...element.querySelectorAll<HTMLInputElement>('input[matInput]')];
    who.value = ' anna@x ';
    who.dispatchEvent(new Event('input'));
    action.value = 'PARTICIPANT';
    action.dispatchEvent(new Event('input'));
    element.querySelector('form')!.dispatchEvent(new Event('submit'));

    http.expectOne('/api/admin/audit?days=30&actor=anna@x&action=PARTICIPANT').flush([]);
  });

  it('shows why the audit cannot be read', () => {
    http
      .expectOne('/api/admin/audit?days=30')
      .flush(
        { code: 'FORBIDDEN', message: 'Only administrators may do this.', issues: [] },
        { status: 403, statusText: 'Forbidden' },
      );
    fixture.detectChanges();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Only administrators may do this.',
    );
  });
});

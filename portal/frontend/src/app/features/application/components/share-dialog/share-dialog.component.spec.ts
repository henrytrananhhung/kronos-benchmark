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

  it('says what access allows, lists who has it, and removes one person', () => {
    http.expectOne('/api/applications/team-x/access').flush({
      sharedWith: [{ email: 'ben@x', grantedAt: '2026-12-20T10:00:00Z' }],
      candidates: ['carl@x'],
    });
    fixture.detectChanges();

    expect(element.textContent).toContain('They cannot see, change or export the setup');
    expect(element.textContent).toContain('ben@x');
    expect(element.textContent).toContain('Removing access stops new runs at once');

    button('Remove the access of ben@x').click();
    http
      .expectOne({ method: 'DELETE', url: '/api/applications/team-x/access/ben%40x' })
      .flush({ sharedWith: [], candidates: ['ben@x', 'carl@x'] });
    fixture.detectChanges();
    expect(element.textContent).toContain('Nobody else has access');
  });

  it('gives access to the chosen registered participant', () => {
    http
      .expectOne('/api/applications/team-x/access')
      .flush({ sharedWith: [], candidates: ['carl@x'] });
    fixture.detectChanges();
    expect(button('Give access').disabled).toBe(true);

    (fixture.componentInstance as unknown as { chosen: { set(value: string): void } }).chosen.set(
      'carl@x',
    );
    fixture.detectChanges();
    button('Give access').click();
    http.expectOne({ method: 'PUT', url: '/api/applications/team-x/access/carl%40x' }).flush({
      sharedWith: [{ email: 'carl@x', grantedAt: '2026-12-20T10:00:00Z' }],
      candidates: [],
    });
    fixture.detectChanges();
    expect(element.textContent).toContain('carl@x');
    expect(element.textContent).toContain('No other registered participant can be added');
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

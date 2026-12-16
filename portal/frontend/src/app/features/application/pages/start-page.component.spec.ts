import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { ConfirmationService } from '../../../shared/components/confirmation-dialog/confirmation.service';
import { ApplicationSummary } from '../../../shared/models/application.model';
import { ValidationIssue } from '../../../shared/models/validation-issue.model';
import { summaryOf } from '../../../shared/testing/application-summary';
import { ConfigurationStore } from '../services/configuration.store';
import { StartPageComponent } from './start-page.component';

const APIS_MISSING: ValidationIssue = {
  severity: 'ERROR',
  location: '',
  message: 'Missing',
  hint: null,
  missing: '/operations',
};
const RUN = { runId: 'r', requestedAt: '2026-12-16T10:00:00Z', verdict: 'PASS' } as const;

describe('StartPageComponent', () => {
  let http: HttpTestingController;
  let store: ConfigurationStore;
  let fixture: ComponentFixture<StartPageComponent>;
  let element: HTMLElement;
  let navigate: ReturnType<typeof vi.spyOn>;
  let confirmed: boolean;

  beforeEach(() => {
    confirmed = true;
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ConfirmationService, useValue: { ask: () => of(confirmed) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(ConfigurationStore);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  function show(saved: ApplicationSummary[]): void {
    fixture = TestBed.createComponent(StartPageComponent);
    element = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/applications').flush(saved);
    fixture.detectChanges();
  }

  function click(label: string): void {
    const controls = [...document.querySelectorAll<HTMLElement>('button, a')];
    controls
      .find(
        (control) =>
          control.getAttribute('aria-label') === label || control.textContent.trim() === label,
      )!
      .click();
    fixture.detectChanges();
  }

  it('says separately what is known about setup, trial and official benchmark', () => {
    show([summaryOf({ lastRuns: [{ ...RUN, preset: 'trial', outdated: true }] })]);

    const row = element.querySelector('tbody tr')!.textContent;
    expect(row).toContain('Complete');
    expect(row).toContain('Passed, before the last change');
    expect(row).toContain('Not run');
    expect(row).not.toMatch(/ready/i);
    expect(element.querySelector('[aria-label="Run a trial with Team X"]')).not.toBeNull();
  });

  it('continues an unfinished setup at its first open step', () => {
    show([summaryOf({ valid: false, issues: [APIS_MISSING] })]);
    expect(element.querySelector('tbody')!.textContent).toContain('2 of 3 steps complete');

    click('Continue with Team X');

    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'apis'], {
      queryParams: { app: 'team-x' },
    });
  });

  it('imports a file exactly as it is and saves nothing', async () => {
    const text = '{\n  "application": {"id":"x","unknown":1.50}\n}\n';
    show([]);
    const field = element.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(field, 'files', { value: [new File([text], 'x.json')] });

    field.dispatchEvent(new Event('change'));
    await vi.waitFor(() => expect(store.text()).toBe(text));

    expect(store.dirty()).toBe(true);
    http.expectNone(({ method }) => method !== 'GET');
  });

  it('without the demo of the portal, opens the saved example or the published one', () => {
    show([summaryOf({ id: 'mock-standard' })]);
    click('Open the demo');
    http.expectOne('/api/demo').flush({ available: false, id: 'demo' });
    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'connection'], {
      queryParams: { app: 'mock-standard' },
    });
    fixture.destroy();

    show([]);
    click('Open the demo');
    http.expectOne('/api/demo').flush({ available: false, id: 'demo' });
    http
      .expectOne('/api/examples')
      .flush([{ id: 'standard-seed', name: '', configuration: '{"demo":1}', seedResponse: '' }]);
    expect(store.text()).toBe('{"demo":1}');
  });

  it('lets the portal create the demo with its key, and opens it at the review', () => {
    show([]);
    click('Open the demo');
    http.expectOne('/api/demo').flush({ available: true, id: 'demo' });
    const created = http.expectOne({ method: 'POST', url: '/api/demo' });
    expect(created.request.body).toBeNull();
    created.flush({ summary: summaryOf({ id: 'demo' }), configuration: '{}' });

    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'review'], {
      queryParams: { app: 'demo' },
    });
    http.expectNone('/api/runs');
  });

  it('asks before unsaved work is lost', () => {
    confirmed = false;
    store.start('{"application":{"name":"Half done"}}');
    show([summaryOf()]);
    expect(element.textContent).toContain('Half done');

    click('Open Team X');

    expect(store.textAt(['application', 'name'])).toBe('Half done');
    expect(navigate).not.toHaveBeenCalled();
  });

  it('duplicates with a new ID and without saving', () => {
    show([summaryOf(), summaryOf({ id: 'team-x-copy' })]);
    click('More for Team X');
    click('Duplicate');
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf(),
      configuration: '{"application":{"id":"team-x","name":"Team X"},"unknown":[1]}',
    });

    expect(JSON.parse(store.text())).toEqual({
      application: { id: 'team-x-copy2', name: 'Team X (copy)' },
      unknown: [1],
    });
    expect(store.summary()).toBeNull();
    http.expectNone(({ method }) => method !== 'GET');
  });

  it('does not duplicate a number that the browser would change', () => {
    show([summaryOf()]);
    click('More for Team X');
    click('Duplicate');
    http.expectOne('/api/applications/team-x').flush({
      summary: summaryOf(),
      configuration: '{"application":{"id":"team-x"},"n":12345678901234567890}',
    });
    fixture.detectChanges();

    expect(store.opened()).toBe(false);
    expect(element.textContent).toContain('would round');
  });

  it.each([true, false])('deletes only after a confirmation (%s)', (answer) => {
    confirmed = answer;
    show([summaryOf()]);
    click('More for Team X');
    click('Delete …');

    if (answer) {
      http.expectOne({ method: 'DELETE', url: '/api/applications/team-x' }).flush(null);
      http.expectOne('/api/applications').flush([]);
    } else {
      http.expectNone(({ method }) => method === 'DELETE');
    }
  });
});

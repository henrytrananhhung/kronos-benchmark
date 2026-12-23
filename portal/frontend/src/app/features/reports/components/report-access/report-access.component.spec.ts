import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { Confirmation } from '../../../../shared/components/confirmation-dialog/confirmation-dialog.component';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { RunSummary } from '../../../../shared/models/run.model';
import { Session } from '../../../../shared/models/session.model';
import { ReportAccessComponent } from './report-access.component';

const RUN = {
  runId: 'r1',
  applicationId: 'team-x',
  owner: 'anna@x',
  visibility: 'PRIVATE',
  managed: true,
} as RunSummary;
const OWNER: Session = { email: 'anna@x', admin: false, mode: 'IAP' };
const ADMIN: Session = { email: 'admin@x', admin: true, mode: 'IAP' };

describe('ReportAccessComponent', () => {
  let http: HttpTestingController;
  let asked: Confirmation[];
  let confirmed: boolean;
  let events: string[];

  beforeEach(() => {
    asked = [];
    events = [];
    confirmed = true;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ConfirmationService,
          useValue: {
            ask: (confirmation: Confirmation) => {
              asked.push(confirmation);
              return of(confirmed);
            },
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  function show(session: Session, run: Partial<RunSummary> = {}) {
    const fixture = TestBed.createComponent(ReportAccessComponent);
    fixture.componentRef.setInput('run', { ...RUN, ...run });
    fixture.componentInstance.changed.subscribe(({ run: changed }) =>
      events.push(changed.visibility),
    );
    fixture.componentInstance.deleted.subscribe(() => events.push('deleted'));
    http.expectOne('/api/me').flush(session);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return {
      element,
      buttons: () => [...element.querySelectorAll('button')].map((b) => b.textContent.trim()),
      click: (index: number) => {
        element.querySelectorAll('button')[index].click();
        fixture.detectChanges();
      },
      fixture,
    };
  }

  it.each([
    ['PRIVATE', 'Share report', 'SHARED', 'Private:'],
    ['SHARED', 'Make private', 'PRIVATE', 'Shared:'],
  ] as const)('lets the owner change a %s report', (visibility, label, next, words) => {
    const { element, buttons, click } = show(OWNER, { visibility });
    expect(element.textContent).toContain(words);
    expect(buttons()).toEqual([label]);

    click(0);

    const request = http.expectOne({ method: 'PUT', url: '/api/runs/r1/visibility' });
    expect(request.request.body).toEqual({ visibility: next });
    request.flush({ run: { ...RUN, visibility: next } });
    expect(events).toEqual([next]);
  });

  it.each([undefined, 'anna@x', 'ben@x'])(
    'names everybody who can read a private report started by %s',
    (startedBy) => {
      const { element } = show(OWNER, { startedBy });

      expect(element.textContent!.replace(/\s+/g, ' ')).toContain(
        'only the owner of the application, the people with whom it is shared and the administrators can read this report',
      );
    },
  );

  it('tells a runner or viewer who else reads the report and offers no publishing', () => {
    const { element, buttons } = show(
      { ...OWNER, email: 'ben@x' },
      { managed: true, mayShare: false },
    );

    expect(element.textContent!.replace(/\s+/g, ' ')).toContain(
      'Everybody with a role on the application and the administrators can read it',
    );
    expect(buttons()).toEqual([]);
  });

  it('offers nothing to somebody who only reads', () => {
    const { element, buttons } = show(
      { ...OWNER, email: 'ben@x' },
      { managed: false, visibility: 'SHARED' },
    );

    expect(element.textContent).toContain('Shared report of anna@x');
    expect(buttons()).toEqual([]);
  });

  it.each([true, false])('deletes for an administrator only after a confirmation (%s)', (yes) => {
    confirmed = yes;
    const { buttons, click } = show(ADMIN);
    expect(buttons()).toEqual(['Share report', 'Delete report …']);

    click(1);

    expect(asked[0].facts).toEqual([
      { label: 'Application ID', value: 'team-x', strong: true },
      { label: 'Run ID', value: 'r1', strong: true },
    ]);
    if (yes) {
      http.expectOne({ method: 'DELETE', url: '/api/runs/r1' }).flush(null);
    } else {
      http.expectNone('/api/runs/r1');
    }
    expect(events).toEqual(yes ? ['deleted'] : []);
  });

  it('keeps the report and says why when it may not be deleted yet', () => {
    const { element, click, fixture } = show(ADMIN);
    click(1);
    http
      .expectOne('/api/runs/r1')
      .flush(
        { code: 'TEST_DATA_LEFT', message: 'Clean it up first.' },
        { status: 409, statusText: 'Conflict' },
      );
    fixture.detectChanges();

    expect(element.textContent).toContain('Clean it up first.');
    expect(events).toEqual([]);
  });

  it('says nothing about sharing where one person works alone', () => {
    const { element, buttons } = show({ email: 'local', admin: true, mode: 'LOCAL' });

    expect(element.querySelector('[data-testid="visibility"]')).toBeNull();
    expect(buttons()).toEqual(['Delete report …']);
  });
});

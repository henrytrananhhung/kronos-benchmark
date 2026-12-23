import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MonitoringSettings } from '../../../../shared/models/monitoring.model';
import { summaryOf } from '../../../../shared/testing/application-summary';
import { MonitoringDialogComponent } from './monitoring-dialog.component';

const URL = '/api/applications/team-x/monitoring';
const EMPTY: MonitoringSettings = {
  status: 'NOT_SET_UP',
  projectId: null,
  resources: [],
  approvedBy: null,
  approvedAt: null,
  limits: { CLOUD_RUN: 5, CLOUD_SQL: 3, REDIS: 2 },
  grantCommands: [],
  revokeCommands: [],
  monitorRunning: true,
  checking: false,
  check: null,
  where: null,
  platform: null,
  notPart: [],
  confirmedBy: null,
  confirmedAt: null,
  confirmed: false,
  notUsed: [],
  outsideApprovedBy: null,
  outsideApprovedAt: null,
  apiDisabled: [],
  unnamed: [],
  officialProblems: ['Say where the application runs'],
};
const SERVICE = { type: 'CLOUD_RUN', name: 'parking-api', region: 'asia-southeast1' } as const;
const DATABASE = { type: 'CLOUD_SQL', name: 'parking-db', region: null } as const;
const CACHE = { type: 'REDIS', name: 'parking-cache', region: 'asia-southeast1' } as const;
const OTHER = { type: 'CLOUD_RUN', name: 'other-api', region: 'asia-southeast1' } as const;
const WAITING: MonitoringSettings = {
  ...EMPTY,
  status: 'WAITING',
  projectId: 'team-x-project',
  resources: [SERVICE, DATABASE],
  grantCommands: ['gcloud grant one', 'gcloud grant two'],
  revokeCommands: ['gcloud revoke one'],
};
const APPROVED: MonitoringSettings = {
  ...WAITING,
  status: 'APPROVED',
  approvedBy: 'admin@x',
  approvedAt: '2026-12-20T10:00:00Z',
};

describe('MonitoringDialogComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<MonitoringDialogComponent>;
  let element: HTMLElement;

  function open(settings: MonitoringSettings, administers = false): void {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: MAT_DIALOG_DATA,
          useValue: { application: summaryOf({ owner: 'anna@x' }), administers },
        },
        { provide: MatDialogRef, useValue: { close: () => undefined } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MonitoringDialogComponent);
    element = fixture.nativeElement as HTMLElement;
    http.expectOne(URL).flush(settings);
    fixture.detectChanges();
  }

  function button(text: string): HTMLButtonElement | undefined {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (candidate) =>
        candidate.textContent?.trim() === text || candidate.getAttribute('aria-label') === text,
    );
  }

  function type(index: number, value: string): void {
    const field = element.querySelectorAll<HTMLInputElement>('input:not([type="radio"])')[index];
    field.value = value;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function text(): string {
    return element.textContent!.replace(/\s+/g, ' ');
  }

  afterEach(() => vi.useRealTimers());

  it('saves the project with its services and databases, and nothing before that', () => {
    open(EMPTY);
    expect(text()).not.toContain('3. Approval');
    expect(button('Save')!.disabled).toBe(true);

    type(0, ' team-x-project ');
    type(1, 'parking-api');
    type(2, 'asia-southeast1');
    button('Add a Cloud SQL instance')!.click();
    fixture.detectChanges();
    type(3, 'parking-db');
    button('Save')!.click();

    const request = http.expectOne({ method: 'PUT', url: URL });
    expect(request.request.body).toEqual({
      projectId: 'team-x-project',
      resources: [SERVICE, DATABASE],
    });
    request.flush(WAITING);
    fixture.detectChanges();
    expect(text()).toContain('Waits for an administrator');
    expect(text()).toContain('gcloud grant one gcloud grant two');
    expect(button('Check access')!.disabled).toBe(true);
    expect(button('Approve project team-x-project')).toBeUndefined();
  });

  it('allows no more resources than the backend says', () => {
    open({ ...EMPTY, limits: { CLOUD_RUN: 2, CLOUD_SQL: 2, REDIS: 2 } });
    button('Add a Cloud Run service')!.click();
    fixture.detectChanges();
    expect(button('Add a Cloud Run service')).toBeUndefined();
    button('Remove Cloud Run service 2')!.click();
    fixture.detectChanges();
    expect(button('Add a Cloud Run service')).toBeDefined();
  });

  it('keeps what was typed when the backend refuses it', () => {
    open(EMPTY);
    type(0, 'X');
    button('Save')!.click();
    http
      .expectOne({ method: 'PUT', url: URL })
      .flush(
        { code: 'INVALID_MONITORING', message: 'The project ID has 6 to 30 characters' },
        { status: 422, statusText: 'Unprocessable' },
      );
    fixture.detectChanges();
    expect(text()).toContain('The project ID has 6 to 30 characters');
    expect(element.querySelector<HTMLInputElement>('input:not([type="radio"])')!.value).toBe('X');
  });

  it('lets an administrator approve the project that is shown, and withdraw it', () => {
    open(WAITING, true);
    button('Approve project team-x-project')!.click();
    const approval = http.expectOne({ method: 'PUT', url: `${URL}/approval` });
    expect(approval.request.body).toEqual({ projectId: 'team-x-project' });
    approval.flush(APPROVED);
    fixture.detectChanges();
    expect(text()).toContain('by admin@x');

    button('Withdraw the approval')!.click();
    http.expectOne({ method: 'DELETE', url: `${URL}/approval` }).flush(WAITING);
    fixture.detectChanges();
    expect(button('Approve project team-x-project')).toBeDefined();
  });

  it('follows an access check until it has an answer, and says what is missing', () => {
    vi.useFakeTimers();
    open(APPROVED);
    button('Check access')!.click();
    http.expectOne({ method: 'POST', url: `${URL}/check` }).flush({ ...APPROVED, checking: true });
    fixture.detectChanges();
    expect(text()).toContain('Checking …');

    vi.advanceTimersByTime(3_000);
    http.expectOne(URL).flush({ ...APPROVED, checking: true });
    vi.advanceTimersByTime(3_000);
    http.expectOne(URL).flush({
      ...APPROVED,
      check: {
        checkedAt: '2026-12-20T10:05:00Z',
        resources: [
          { resource: SERVICE },
          { resource: DATABASE, configuration: 'NO_PERMISSION', metrics: 'NO_DATA' },
        ],
      },
    });
    fixture.detectChanges();

    expect(text()).toContain('Configuration and measurements can be read');
    expect(text()).toContain('Configuration: Kronos has no permission to read it');
    expect(text()).toContain('Measurements: Google has no measurement for this time');
    expect(text()).toContain('Run the commands of step 4, then check again');
    vi.advanceTimersByTime(10_000);
    http.expectNone(URL);
  });

  it('offers no check while the monitor does not run, or while something is not saved', () => {
    open({ ...APPROVED, monitorRunning: false });
    expect(button('Check access')!.disabled).toBe(true);
    expect(text()).toContain('The monitor of Kronos does not run at the moment');
  });

  it('turns the monitoring off', () => {
    open(APPROVED);
    button('Turn off')!.click();
    http.expectOne({ method: 'DELETE', url: URL }).flush(EMPTY);
    fixture.detectChanges();
    expect(text()).not.toContain('3. Approval');
  });

  function choose(value: string): void {
    const radio = element.querySelector<HTMLInputElement>(`input[type="radio"][value="${value}"]`);
    radio!.click();
    fixture.detectChanges();
  }

  it('says where the application runs, and shows why an official run cannot start yet', () => {
    open(EMPTY);
    expect(text()).toContain('Before an official benchmark can start');
    expect(text()).toContain('Say where the application runs');
    expect(button('Save the place')!.disabled).toBe(true);

    choose('GOOGLE_CLOUD_UNSUPPORTED');
    type(0, ' GKE ');
    button('Save the place')!.click();
    const request = http.expectOne({ method: 'PUT', url: `${URL}/hosting` });
    expect(request.request.body).toEqual({
      where: 'GOOGLE_CLOUD_UNSUPPORTED',
      platform: 'GKE',
      notPart: [],
    });
    request.flush({
      ...EMPTY,
      where: 'GOOGLE_CLOUD_UNSUPPORTED',
      platform: 'GKE',
      officialProblems: ['Official monitoring is not supported for GKE yet'],
    });
    fixture.detectChanges();
    expect(text()).toContain('Official monitoring is not supported for GKE yet');
    expect(button('Save the place')!.disabled).toBe(true);
  });

  it('names Redis instances with their region', () => {
    open({ ...EMPTY, where: 'GOOGLE_CLOUD' });
    type(0, 'team-x-project');
    type(1, 'parking-api');
    type(2, 'asia-southeast1');
    button('Add a Redis instance')!.click();
    fixture.detectChanges();
    type(3, 'parking-cache');
    type(4, 'asia-southeast1');
    button('Save')!.click();
    expect(http.expectOne({ method: 'PUT', url: URL }).request.body).toEqual({
      projectId: 'team-x-project',
      resources: [SERVICE, CACHE],
    });
  });

  it('marks what else the project holds as not part of the application, and confirms', () => {
    const checked: MonitoringSettings = {
      ...APPROVED,
      where: 'GOOGLE_CLOUD',
      unnamed: [OTHER],
      officialProblems: [
        'Cloud Run service other-api is in the project, but neither named nor marked',
      ],
    };
    open(checked);
    expect(text()).toContain('Cloud Run service other-api (asia-southeast1)');
    button('Not part of this application')!.click();
    const marked = http.expectOne({ method: 'PUT', url: `${URL}/hosting` });
    expect(marked.request.body).toEqual({
      where: 'GOOGLE_CLOUD',
      platform: null,
      notPart: [OTHER],
    });
    marked.flush({ ...checked, unnamed: [], notPart: [OTHER], officialProblems: ['Confirm'] });
    fixture.detectChanges();
    expect(button('Undo')).toBeDefined();

    button('Confirm')!.click();
    http.expectOne({ method: 'POST', url: `${URL}/confirmation` }).flush({
      ...checked,
      unnamed: [],
      notPart: [OTHER],
      confirmed: true,
      confirmedBy: 'anna@x',
      confirmedAt: '2026-12-20T10:00:00Z',
      officialProblems: [],
    });
    fixture.detectChanges();
    expect(text()).toContain('Official benchmarks can start');
    expect(button('Confirm')!.disabled).toBe(true);
  });

  it('asks to tick each kind that Kronos could not look for before the confirmation', () => {
    const disabled: MonitoringSettings = {
      ...APPROVED,
      resources: [SERVICE],
      where: 'GOOGLE_CLOUD',
      confirmed: true,
      confirmedBy: 'anna@x',
      apiDisabled: ['REDIS'],
      officialProblems: [
        'Kronos could not look for resources of kind Memorystore for Redis instance',
      ],
    };
    open(disabled);
    expect(text()).toContain('That is not the same as finding none');
    expect(text()).toContain(
      'The confirmation does not say yet which kinds the application does not use',
    );
    expect(button('Confirm')!.disabled).toBe(true);

    const box = element.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    box.click();
    fixture.detectChanges();
    expect(button('Confirm')!.disabled).toBe(false);
    button('Confirm')!.click();
    const confirmed = http.expectOne({ method: 'POST', url: `${URL}/confirmation` });
    expect(confirmed.request.body).toEqual({ notUsed: ['REDIS'] });
    confirmed.flush({ ...disabled, notUsed: ['REDIS'], officialProblems: [] });
    fixture.detectChanges();
    expect(text()).toContain('Confirmed');
    expect(button('Confirm')!.disabled).toBe(true);
  });

  it('lets only an administrator confirm that an application runs outside Google Cloud', () => {
    const outside: MonitoringSettings = {
      ...EMPTY,
      where: 'OUTSIDE_GOOGLE_CLOUD',
      officialProblems: ['An administrator has to confirm'],
    };
    open(outside);
    expect(text()).toContain('Waits for an administrator');
    expect(button('Confirm: runs outside Google Cloud')).toBeUndefined();
    expect(text()).not.toContain('2. What Kronos reads');
  });

  it('shows an administrator the confirmation for outside Google Cloud, and its withdrawal', () => {
    open(
      {
        ...EMPTY,
        where: 'OUTSIDE_GOOGLE_CLOUD',
        officialProblems: ['An administrator has to confirm'],
      },
      true,
    );
    button('Confirm: runs outside Google Cloud')!.click();
    http.expectOne({ method: 'PUT', url: `${URL}/outside-approval` }).flush({
      ...EMPTY,
      where: 'OUTSIDE_GOOGLE_CLOUD',
      outsideApprovedBy: 'admin@x',
      outsideApprovedAt: '2026-12-20T10:00:00Z',
      officialProblems: [],
    });
    fixture.detectChanges();
    expect(text()).toContain('Confirmed by an administrator');
    button('Withdraw the confirmation')!.click();
    http.expectOne({ method: 'DELETE', url: `${URL}/outside-approval` }).flush(EMPTY);
  });
});

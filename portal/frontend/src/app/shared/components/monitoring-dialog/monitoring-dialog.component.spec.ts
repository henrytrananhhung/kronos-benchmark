import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import {
  ComponentState,
  ComponentStatus,
  MonitoringSettings,
  ResourceType,
} from '~/shared/models/monitoring.model';
import { summaryOf } from '~/shared/testing/application-summary';
import { MonitoringDialogComponent } from './monitoring-dialog.component';

const URL = '/api/applications/team-x/monitoring';

/** Every kind as the backend answers it, with the given states. */
function components(
  states: Partial<Record<ResourceType, ComponentState>>,
  problems: Partial<Record<ResourceType, string[]>> = {},
): ComponentStatus[] {
  return (['CLOUD_RUN', 'CLOUD_SQL', 'REDIS'] as const).map((type) => ({
    type,
    required: type !== 'REDIS',
    state: states[type] ?? 'NOT_CONFIGURED',
    problems: problems[type] ?? [],
  }));
}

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
  outsideApprovedBy: null,
  outsideApprovedAt: null,
  components: components({}),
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

  /** What the part of one kind says. */
  function card(title: string): string {
    return element
      .querySelector(`.component[aria-label="${title}"]`)!
      .textContent.replace(/\s+/g, ' ');
  }

  function text(): string {
    return element.textContent.replace(/\s+/g, ' ');
  }

  afterEach(() => vi.useRealTimers());

  it('saves the project with its services and databases, and nothing before that', () => {
    open(EMPTY);
    expect(text()).not.toContain('4. Access and confirmation');
    expect(button('Save')!.disabled).toBe(true);

    type(0, ' team-x-project ');
    type(1, 'parking-api');
    type(2, 'asia-southeast1');
    type(3, 'parking-db');
    button('Save')!.click();

    const request = http.expectOne({ method: 'PUT', url: URL });
    expect(request.request.body).toEqual({
      projectId: 'team-x-project',
      resources: [SERVICE, DATABASE],
    });
    request.flush(WAITING);
    fixture.detectChanges();
    expect(text()).toContain('Project waits for an administrator');
    expect(text()).toContain('gcloud grant one gcloud grant two');
    expect(button('Check access')!.disabled).toBe(true);
    expect(button('Approve project team-x-project')).toBeUndefined();
  });

  it('has help beside its title that opens a new tab, so nothing that was typed is lost', () => {
    open(EMPTY);
    const help = element.querySelector<HTMLAnchorElement>('.title kronos-guide-link a')!;

    expect(help.getAttribute('href')).toBe('/my-app/guide/monitoring');
    expect(help.target).toBe('_blank');
    expect(element.querySelector('h2')!.contains(help)).toBe(false);
  });

  it('allows no more resources than the backend says', () => {
    open({ ...EMPTY, limits: { CLOUD_RUN: 2, CLOUD_SQL: 2, REDIS: 2 } });
    button('Add another Cloud Run service')!.click();
    fixture.detectChanges();
    expect(button('Add another Cloud Run service')).toBeUndefined();
    button('Remove Cloud Run service 2')!.click();
    fixture.detectChanges();
    expect(button('Add another Cloud Run service')).toBeDefined();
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
    // The reason stands beside the button that was pressed, so nobody has to scroll to it.
    expect(element.querySelector('mat-dialog-actions [role="alert"]')!.textContent).toContain(
      'The project ID has 6 to 30 characters',
    );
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
      where: 'GOOGLE_CLOUD',
      components: components(
        { CLOUD_RUN: 'READY', CLOUD_SQL: 'ACCESS_DENIED' },
        { CLOUD_SQL: ['Kronos has no permission to read Cloud SQL instance parking-db'] },
      ),
      officialProblems: ['Kronos has no permission to read Cloud SQL instance parking-db'],
    });
    fixture.detectChanges();

    expect(card('Cloud Run')).toContain('Ready');
    expect(card('Cloud SQL')).toContain('Access denied');
    expect(card('Cloud SQL')).toContain('Kronos has no permission to read');
    // At the top only what to look at, not the sentence once more.
    expect(element.querySelector('.readiness')!.textContent).toContain(
      'Cloud SQL: access denied, see step 2',
    );
    expect(text().match(/has no permission to read/g)).toHaveLength(1);
    expect(text()).toContain('A new role can take a few minutes to work');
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
    button('Turn off monitoring')!.click();
    http.expectOne({ method: 'DELETE', url: URL }).flush(EMPTY);
    fixture.detectChanges();
    expect(text()).not.toContain('4. Access and confirmation');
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
    expect(button('Save')!.disabled).toBe(true);

    choose('GOOGLE_CLOUD_UNSUPPORTED');
    type(0, ' GKE ');
    button('Save')!.click();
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
    expect(button('Save')!.disabled).toBe(true);
  });

  it('saves the place and the names with one button, and keeps the names when they are refused', () => {
    open(EMPTY);
    choose('GOOGLE_CLOUD');
    type(0, 'X');
    button('Save')!.click();
    http.expectOne({ method: 'PUT', url: `${URL}/hosting` }).flush({
      ...EMPTY,
      where: 'GOOGLE_CLOUD',
    });
    http
      .expectOne({ method: 'PUT', url: URL })
      .flush(
        { code: 'INVALID_MONITORING', message: 'The project ID has 6 to 30 characters' },
        { status: 422, statusText: 'Unprocessable' },
      );
    fixture.detectChanges();
    expect(text()).toContain('Not saved yet');

    // The place is saved: only the names are sent again. A row in which nothing was entered is no resource.
    type(0, 'team-x-project');
    type(3, 'parking-db');
    button('Save')!.click();
    http.expectNone({ method: 'PUT', url: `${URL}/hosting` });
    expect(http.expectOne({ method: 'PUT', url: URL }).request.body).toEqual({
      projectId: 'team-x-project',
      resources: [DATABASE],
    });
  });

  it('shows Redis as optional, without fields and without a claim, until somebody adds it', () => {
    open({
      ...APPROVED,
      where: 'GOOGLE_CLOUD',
      confirmed: true,
      components: components({ CLOUD_RUN: 'READY', CLOUD_SQL: 'READY' }),
      officialProblems: [],
    });
    expect(text()).toContain('Official benchmarks can start');
    expect(card('Memorystore for Redis')).toContain('Not configured');
    expect(card('Memorystore for Redis')).toContain('they never stop a benchmark');
    expect(card('Memorystore for Redis')).not.toMatch(/not used|does not use/i);
    expect(element.querySelectorAll('[aria-label="Memorystore for Redis"] input')).toHaveLength(0);

    button('Add Redis monitoring')!.click();
    fixture.detectChanges();
    type(4, 'parking-cache');
    type(5, 'asia-southeast1');
    button('Save')!.click();
    expect(http.expectOne({ method: 'PUT', url: URL }).request.body).toEqual({
      projectId: 'team-x-project',
      resources: [SERVICE, DATABASE, CACHE],
    });
  });

  it('shows Redis that cannot be read as a warning that stops nothing', () => {
    open({
      ...APPROVED,
      where: 'GOOGLE_CLOUD',
      resources: [SERVICE, DATABASE, CACHE],
      confirmed: true,
      components: components(
        { CLOUD_RUN: 'READY', CLOUD_SQL: 'READY', REDIS: 'ACCESS_DENIED' },
        {
          REDIS: ['Kronos has no permission to read Memorystore for Redis instance parking-cache'],
        },
      ),
      officialProblems: [],
    });
    expect(text()).toContain('Official benchmarks can start');
    expect(card('Memorystore for Redis')).toContain('Access denied');
    expect(card('Memorystore for Redis')).toContain('no permission to read');
    expect(card('Memorystore for Redis')).toContain('Official benchmarks can start without it');
    expect(element.querySelector('[aria-label="Memorystore for Redis"] .symbol')!).toHaveProperty(
      'dataset.tone',
      'warning',
    );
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
    button(
      'Cloud Run service other-api (asia-southeast1) is not part of this application',
    )!.click();
    const marked = http.expectOne({ method: 'PUT', url: `${URL}/hosting` });
    expect(marked.request.body).toEqual({
      where: 'GOOGLE_CLOUD',
      platform: null,
      notPart: [OTHER],
    });
    marked.flush({ ...checked, unnamed: [], notPart: [OTHER], officialProblems: ['Confirm'] });
    fixture.detectChanges();
    expect(card('Cloud Run')).toContain('marked as not part of this application');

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

  it('lets only an administrator confirm that an application runs outside Google Cloud', () => {
    const outside: MonitoringSettings = {
      ...EMPTY,
      where: 'OUTSIDE_GOOGLE_CLOUD',
      officialProblems: ['An administrator has to confirm'],
    };
    open(outside);
    expect(text()).toContain('Waits for an administrator');
    expect(button('Confirm: runs outside Google Cloud')).toBeUndefined();
    expect(text()).not.toContain('2. Required for official benchmarks');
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

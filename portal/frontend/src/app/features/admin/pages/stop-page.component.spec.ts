import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { StopAnswer } from '../models/admin.model';
import { StopPageComponent } from './stop-page.component';

const URL = '/api/admin/stop';
const STOPPING: StopAnswer = { stopping: true, reasons: [] };
const RUNNING: StopAnswer = {
  stopping: false,
  reasons: ['A benchmark is running.', 'A cleanup is waiting.'],
};

describe('StopPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<StopPageComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  function open(admin = true, mode = 'IAP'): void {
    fixture = TestBed.createComponent(StopPageComponent);
    element = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/me').flush({ email: 'anna@x.com', admin, mode });
    fixture.detectChanges();
  }

  const text = () => element.textContent.replace(/\s+/g, ' ');
  const button = () => element.querySelector('button');

  /** Confirms, and lets the VM answer. */
  function stop(answer: StopAnswer): void {
    button()!.click();
    http.expectOne({ method: 'POST', url: URL }).flush(answer);
    fixture.detectChanges();
  }

  /** The next question of the page after a stop has begun; null: Kronos cannot be reached. */
  function next(answer: StopAnswer | null): void {
    vi.advanceTimersByTime(3_000);
    const question = http.expectOne({ method: 'GET', url: URL });
    if (answer) {
      question.flush(answer);
    } else {
      question.flush('no healthy upstream', { status: 503, statusText: 'Service Unavailable' });
    }
    fixture.detectChanges();
  }

  it.each([
    ['a participant', false, 'IAP', 'Only an administrator can stop Kronos'],
    ['a local Kronos', true, 'LOCAL', 'docker compose stop'],
  ])('offers nothing to %s', (_, admin, mode, explanation) => {
    open(admin, mode);

    expect(button()).toBeNull();
    expect(text()).toContain(explanation);
  });

  it('asks for nothing until the administrator confirms, and then only once', () => {
    open();
    http.expectNone(URL);

    button()!.click();
    fixture.detectChanges();

    expect(button()!.disabled).toBe(true);
    http.expectOne({ method: 'POST', url: URL }).flush(RUNNING);
  });

  it('says why Kronos keeps running, and lets the administrator try again', () => {
    open();
    stop(RUNNING);

    expect(text()).toContain('Kronos keeps running');
    expect([...element.querySelectorAll('li')].map((reason) => reason.textContent)).toEqual(
      RUNNING.reasons,
    );
    expect(button()!.disabled).toBe(false);
    vi.advanceTimersByTime(10_000);
    http.expectNone(URL);
  });

  it('expects that Kronos no longer answers, and stops asking after some minutes', () => {
    open();
    stop(STOPPING);
    expect(button()).toBeNull();
    expect(text()).toContain('It stops answering in a few seconds');

    next(STOPPING);
    next(null);
    expect(text()).toContain('It no longer answers, as expected');

    for (let asked = 2; asked < 60; asked++) {
      next(null);
    }
    vi.advanceTimersByTime(10_000);
    http.expectNone(URL);
    expect(text()).toContain('Kronos is switching off');
  });

  it('says so when a stop that has begun failed and Kronos was started again', () => {
    open();
    stop(STOPPING);
    next(null);
    next(RUNNING);

    expect(text()).toContain('Kronos is running again');
    expect(text()).toContain('A benchmark is running.');
    expect(button()).not.toBeNull();
    vi.advanceTimersByTime(10_000);
    http.expectNone(URL);
  });

  it('shows no empty list when somebody has started Kronos again', () => {
    open();
    stop(STOPPING);
    next(null);
    next({ stopping: false, reasons: [] });

    expect(text()).toContain('Kronos is running again');
    expect(element.querySelector('ul')).toBeNull();
  });

  it('shows why the portal refused to ask', () => {
    open();
    button()!.click();
    http
      .expectOne({ method: 'POST', url: URL })
      .flush(
        { code: 'STOP_IN_PROGRESS', message: 'Another administrator is stopping Kronos right now' },
        { status: 409, statusText: 'Conflict' },
      );
    fixture.detectChanges();

    expect(text()).toContain('Another administrator is stopping Kronos right now');
    expect(button()!.disabled).toBe(false);
  });
});

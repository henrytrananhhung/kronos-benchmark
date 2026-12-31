import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { StartRun } from '~/shared/models/run.model';
import { MIX, SETTINGS } from '~/shared/testing/workload-settings';
import { RunFormComponent } from './run-form.component';

/** A preview as the backend would answer, with numbers that the page must show unchanged. */
function plan(preset: string, executions: { id: string; planned: number[] }[]) {
  return {
    preset,
    category: preset === 'custom' ? 'CUSTOM' : preset === 'trial' ? 'TRIAL' : 'OFFICIAL',
    official: preset !== 'custom' && preset !== 'trial',
    executions: executions.map(({ id, planned: [reserve, spaces, deposit] }) => ({
      ...SETTINGS.trial,
      id,
      planned: { reserve, spaces, deposit },
      scheduledOperations: reserve + spaces + deposit,
    })),
    scheduledOperations: 0,
    planned: { reserve: 0, spaces: 0, deposit: 0 },
  };
}

describe('RunFormComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<RunFormComponent>;
  let element: HTMLElement;
  let started: StartRun[];

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RunFormComponent);
    fixture.componentRef.setInput('applicationId', 'team-x');
    element = fixture.nativeElement as HTMLElement;
    started = [];
    fixture.componentInstance.started.subscribe((run) => started.push(run));
    fixture.detectChanges();
    http.expectOne('/api/workloads').flush(SETTINGS);
    settle();
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  function settle(): void {
    fixture.detectChanges();
    vi.advanceTimersByTime(300);
    fixture.detectChanges();
  }

  /** Answers the one open preview request and returns what was asked. */
  function answer(body: object, status = 200): { preset: string; options: object } {
    const request = http.expectOne('/api/workloads/preview');
    const asked = request.request.body as { preset: string; options: object };
    if (status === 200) {
      request.flush(body);
    } else {
      request.flush(body, { status, statusText: 'Unprocessable' });
    }
    fixture.detectChanges();
    return asked;
  }

  function submit(): void {
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
  }

  const planned = () => fixture.componentInstance.planned();

  function type(selector: string, value: string): void {
    const field = element.querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    settle();
  }

  function choose(position: number): void {
    element
      .querySelectorAll<HTMLInputElement>('kronos-preset-choice input[type="radio"]')
      [position].click();
    settle();
  }

  function click(text: string): void {
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((candidate) => candidate.textContent?.trim() === text)!
      .click();
    settle();
  }

  /** Types into a field that has the cursor, without waiting afterwards. */
  function press(selector: string, value: string): void {
    const field = element.querySelector<HTMLInputElement>(selector)!;
    field.focus();
    field.value = value;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('explains the workloads in a new tab, so the chosen settings stay', () => {
    answer(plan('trial', []));
    const help = element.querySelector<HTMLAnchorElement>('mat-card-header kronos-guide-link a')!;

    expect(help.getAttribute('href')).toBe('/my-app/guide/benchmarks');
    expect(help.target).toBe('_blank');
  });

  it('asks for the plan of a chosen workload at once, and only once', () => {
    answer(plan('trial', []));
    element
      .querySelectorAll<HTMLInputElement>('kronos-preset-choice input[type="radio"]')[2]
      .click();
    fixture.detectChanges();
    expect(planned()).toBe(false);
    vi.advanceTimersByTime(0);

    expect(answer(plan('sustained', [])).preset).toBe('sustained');
    expect(planned()).toBe(true);
    settle();
    http.expectNone('/api/workloads/preview');
    expect(planned()).toBe(true);
  });

  it('asks only when somebody who types pauses, and starts nothing before', () => {
    answer(plan('trial', []));
    choose(2);
    answer(plan('sustained', []));

    press('[formControlName="executions"]', '2');
    vi.advanceTimersByTime(200);
    press('[formControlName="executions"]', '3');
    vi.advanceTimersByTime(200);
    http.expectNone('/api/workloads/preview');
    submit();
    expect(started).toEqual([]);

    vi.advanceTimersByTime(50);
    expect(answer(plan('sustained', [])).options).toEqual(
      expect.objectContaining({ executions: 3 }),
    );
    expect(planned()).toBe(true);
  });

  it('never shows the plan of the values before beside new ones', () => {
    answer(plan('trial', []));
    choose(2);
    const before = http.expectOne('/api/workloads/preview');

    press('[formControlName="executions"]', '2');

    expect(before.cancelled).toBe(true);
    vi.advanceTimersByTime(250);
    answer(plan('sustained', []));
  });

  it('starts the fixed trial without options, and shows its size from the backend', () => {
    expect(answer(plan('trial', [{ id: 'trial', planned: [210, 60, 30] }]))).toEqual({
      preset: 'trial',
      options: {},
    });
    expect(element.textContent).toContain('50 users, 20 operations per second for 15 seconds');
    expect(element.textContent).toContain('It says nothing about performance');
    expect(element.querySelector('.plan')!.textContent).toContain('210');

    submit();

    expect(started).toEqual([{ applicationId: 'team-x', preset: 'trial', options: {} }]);
  });

  it('shows the official race as fixed, with 1,000 users and 1,000 virtual users', () => {
    answer(plan('trial', []));
    choose(1);

    expect(answer(plan('race', [{ id: 'race', planned: [1000, 0, 0] }]))).toEqual({
      preset: 'race',
      options: {},
    });
    expect(element.textContent).toContain('1,000 distinct users and 1,000 virtual users');
    expect(element.textContent).toContain('Required for an official race');
    expect(element.querySelectorAll('[formControlName]').length).toBe(0);
    submit();
    expect(started[0].preset).toBe('race');
  });

  it('sends the recommended official sustained settings, and refuses less than 70% reservations', () => {
    answer(plan('trial', []));
    choose(2);
    expect(
      answer(plan('sustained', [{ id: 'sustained-1', planned: [189000, 54000, 27000] }])),
    ).toEqual({
      preset: 'sustained',
      options: { executions: 1, preAllocatedVUs: 1500, maxVUs: 4000, mix: MIX },
    });
    expect(element.textContent).toContain('Recommended settings that you may change');
    expect(element.textContent).toContain('1,500 pre-allocated virtual users');
    expect(element.textContent).toContain('1,500 virtual users do not guarantee 1,500 operations');
    expect(element.textContent).toContain('not been tested with a full official load');
    expect(element.querySelector('.plan')!.textContent).toContain('189,000');

    type('[data-share="reserve"]', '60');
    type('[data-share="spaces"]', '30');
    http.expectNone('/api/workloads/preview');
    expect(planned()).toBe(false);
    expect(element.textContent).toContain('Correct the marked fields');

    click('Restore recommended');
    expect(answer(plan('sustained', [{ id: 'sustained-1', planned: [1, 1, 1] }])).options).toEqual({
      executions: 1,
      preAllocatedVUs: 1500,
      maxVUs: 4000,
      mix: MIX,
    });
    expect(planned()).toBe(true);
  });

  it('accepts another official mix and more executions, and shows the reason when the backend refuses', () => {
    answer(plan('trial', []));
    choose(2);
    answer(plan('sustained', []));
    type('[formControlName="executions"]', '2');
    expect(answer(plan('sustained', [])).options).toEqual(
      expect.objectContaining({ executions: 2 }),
    );
    type('[data-share="reserve"]', '80');
    type('[data-share="spaces"]', '10');

    expect(answer({ code: 'INVALID_OPTIONS', message: 'Not allowed here' }, 422).options).toEqual({
      executions: 2,
      preAllocatedVUs: 1500,
      maxVUs: 4000,
      mix: { reserve: 80, spaces: 10, deposit: 10 },
    });
    expect(element.querySelector('.plan-problem')!.textContent).toContain('Not allowed here');
    expect(fixture.componentInstance.mistake()).toBe('Not allowed here');
    expect(planned()).toBe(false);
  });

  it('makes a custom single-operation load in one click, and labels it as never official', () => {
    answer(plan('trial', []));
    choose(4);
    answer(plan('custom', []));
    expect(element.textContent).toContain('Never official');

    click('Reading spaces only');

    expect(answer(plan('custom', [{ id: 'sustained-1', planned: [0, 300, 0] }])).options).toEqual({
      shape: 'SUSTAINED',
      users: 50,
      ratePerSecond: 20,
      durationSeconds: 15,
      executions: 1,
      mix: { reserve: 0, spaces: 100, deposit: 0 },
    });
    submit();
    expect(started[0]).toEqual(
      expect.objectContaining({
        preset: 'custom',
        options: expect.objectContaining({ shape: 'SUSTAINED' }) as unknown,
      }),
    );
  });

  it('asks only for the users of a custom race', () => {
    answer(plan('trial', []));
    choose(4);
    answer(plan('custom', []));
    element
      .querySelectorAll<HTMLInputElement>('mat-radio-group[formControlName="shape"] input')[1]
      .click();
    settle();
    expect(answer(plan('custom', [])).options).toEqual({ shape: 'RACE', users: 1000 });
    expect(element.querySelector('[formControlName="ratePerSecond"]')).toBeNull();

    type('[formControlName="raceUsers"]', '100');
    expect(answer(plan('custom', [{ id: 'race', planned: [100, 0, 0] }])).options).toEqual({
      shape: 'RACE',
      users: 100,
    });
  });

  it('starts nothing while it is locked', () => {
    answer(plan('trial', []));
    fixture.componentRef.setInput('locked', true);
    fixture.detectChanges();
    submit();

    expect(started).toEqual([]);
  });

  it('shows the entered values again, and marks those that are wrong', () => {
    answer(plan('trial', []));
    choose(2);
    answer(plan('sustained', []));
    type('[formControlName="executions"]', '900');
    fixture.destroy();

    fixture = TestBed.createComponent(RunFormComponent);
    fixture.componentRef.setInput('applicationId', 'team-x');
    element = fixture.nativeElement as HTMLElement;
    settle();

    expect(element.querySelector<HTMLInputElement>('[formControlName="executions"]')!.value).toBe(
      '900',
    );
    expect(element.querySelector('mat-error')).not.toBeNull();
    expect(fixture.componentInstance.mistake()).toBe('Correct the marked fields.');
  });
});

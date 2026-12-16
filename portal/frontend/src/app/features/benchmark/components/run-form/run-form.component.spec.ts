import { ComponentFixture, TestBed } from '@angular/core/testing';
import { StartRun } from '../../../../shared/models/run.model';
import { RunFormComponent } from './run-form.component';

describe('RunFormComponent', () => {
  let fixture: ComponentFixture<RunFormComponent>;
  let element: HTMLElement;
  let started: StartRun[];

  beforeEach(() => {
    fixture = TestBed.createComponent(RunFormComponent);
    fixture.componentRef.setInput('applicationId', 'team-x');
    element = fixture.nativeElement as HTMLElement;
    started = [];
    fixture.componentInstance.started.subscribe((run) => started.push(run));
    fixture.detectChanges();
  });

  function submit(): void {
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
  }

  function type(name: string, value: string): void {
    const field = element.querySelector<HTMLInputElement>(`[formControlName="${name}"]`)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function choose(position: number): void {
    element.querySelectorAll<HTMLInputElement>('input[type="radio"]')[position].click();
    fixture.detectChanges();
  }

  it('starts a trial with the chosen size', () => {
    type('users', '5');
    submit();

    expect(started).toEqual([
      {
        applicationId: 'team-x',
        preset: 'trial',
        options: { users: 5, ratePerSecond: 20, durationSeconds: 15 },
      },
    ]);
  });

  it('never sends trial settings for an official preset, even when they are wrong', () => {
    type('users', '0');
    expect(element.querySelector<HTMLButtonElement>('[type="submit"]')!.disabled).toBe(true);

    choose(1);
    submit();

    expect(started).toEqual([{ applicationId: 'team-x', preset: 'race', options: {} }]);
  });

  it('does not start twice or with an obstacle', () => {
    fixture.componentRef.setInput('obstacle', 'No worker');
    fixture.detectChanges();
    submit();
    fixture.componentRef.setInput('obstacle', null);
    fixture.componentRef.setInput('busy', true);
    fixture.detectChanges();
    submit();

    expect(started).toEqual([]);
  });
});

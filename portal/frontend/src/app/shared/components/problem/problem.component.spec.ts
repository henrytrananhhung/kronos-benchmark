import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ApiError } from '~/core/services/api-error';
import { ProblemComponent } from './problem.component';

@Component({
  imports: [ProblemComponent],
  template: '<kronos-problem [problem]="problem()"><button>Reload</button></kronos-problem>',
})
class HostComponent {
  readonly problem = signal<ApiError>({ code: 'X', message: 'It was changed.', issues: [] });
}

describe('ProblemComponent', () => {
  it('announces the reason, with its findings and what to do', () => {
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const alert = element.querySelector('[role="alert"]')!;
    expect(alert.textContent).toContain('It was changed.');
    expect(alert.querySelector('button')?.textContent).toBe('Reload');
    expect(alert.querySelector('kronos-issue-list')).toBeNull();

    fixture.componentInstance.problem.set({
      code: 'INVALID',
      message: 'It is not valid.',
      issues: [
        { severity: 'ERROR', location: '/money', message: 'Unit missing', hint: '', missing: null },
      ],
    });
    fixture.detectChanges();
    expect(alert.querySelector('kronos-issue-list')?.textContent).toContain('/money');
  });
});

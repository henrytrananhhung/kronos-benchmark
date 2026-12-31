import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { StepIntroComponent } from './step-intro.component';

@Component({
  imports: [StepIntroComponent],
  template: `<kronos-step-intro
    heading="Connection"
    need="A URL"
    application="Offer Seed"
    done="Saved"
    [guide]="['authentication', 'management-api']"
    >Why it matters</kronos-step-intro
  >`,
})
class HostComponent {}

describe('StepIntroComponent', () => {
  it('says what the step is for, what it needs and when it is finished, and names its guide sections', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('h2')!.textContent).toBe('Connection');
    expect(element.querySelector('.purpose')!.textContent).toBe('Why it matters');
    expect([...element.querySelectorAll('dl > div')].map((entry) => entry.textContent)).toEqual([
      'What you needA URL',
      'What your application must doOffer Seed',
      'Finished whenSaved',
    ]);
    expect(
      [...element.querySelectorAll('a')].map((link) => [
        link.textContent,
        link.getAttribute('href'),
      ]),
    ).toEqual([
      ['Integration Guide: Authentication (opens in a new tab)', '/my-app/guide/authentication'],
      [
        'Integration Guide: Rules for all three (opens in a new tab)',
        '/my-app/guide/management-api',
      ],
    ]);
  });
});

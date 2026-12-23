import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { summaryOf } from '~/shared/testing/application-summary';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SetupFlow } from '~/features/application/services/setup-flow.service';
import { StepBarComponent } from './step-bar.component';

describe('StepBarComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<StepBarComponent>;
  let element: HTMLElement;
  const button = (text: string) =>
    [...element.querySelectorAll('button')].find((item) => item.textContent.trim() === text);

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    store = TestBed.inject(ConfigurationStore);
    store.start('{"application":{"id":"team-x"}}');
    fixture = TestBed.createComponent(StepBarComponent);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  it('shows Back, Save draft and Continue in one place', () => {
    let next = 0;
    let back = 0;
    fixture.componentInstance.next.subscribe(() => next++);
    fixture.componentInstance.back.subscribe(() => back++);

    button('Continue')!.click();
    button('Back')!.click();

    expect([next, back]).toEqual([1, 1]);
    expect(element.getAttribute('role')).toBe('group');
  });

  it('saves a draft without leaving the step, and says when nothing is left to save', () => {
    store.set(['application', 'name'], 'Team X');
    fixture.detectChanges();

    button('Save draft')!.click();
    const http = TestBed.inject(HttpTestingController);
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: store.text() });
    fixture.detectChanges();

    expect(button('Draft saved')!.disabled).toBe(true);
  });

  it('shows a short problem of saving beside the buttons, and points to a list of reasons', () => {
    const flow = TestBed.inject(SetupFlow);
    flow.error.set({ code: 'X', message: 'Enter a name first.', issues: [] });
    fixture.detectChanges();
    expect(element.querySelector('[role="status"]')!.textContent).toContain('Enter a name first.');

    flow.error.set({
      code: 'X',
      message: 'Refused',
      issues: [{ severity: 'ERROR', location: '/a', message: 'Wrong', hint: null, missing: null }],
    });
    fixture.detectChanges();
    expect(element.querySelector('[role="status"]')!.textContent).toContain(
      'The reasons are listed at the top of the page.',
    );
  });

  it('hides Back on the first step', () => {
    fixture.componentRef.setInput('backShown', false);
    fixture.detectChanges();

    expect(button('Back')).toBeUndefined();
  });
});

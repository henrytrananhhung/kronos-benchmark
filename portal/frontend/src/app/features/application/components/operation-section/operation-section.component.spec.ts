import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { OperationSectionComponent } from './operation-section.component';

const SPACES = { method: 'GET', path: '/api/spaces', outcomes: [], board: {} };

describe('OperationSectionComponent', () => {
  function create(applicationAuth?: object) {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const store = TestBed.inject(ConfigurationStore);
    store.start(
      JSON.stringify({
        application: { id: 'x', name: 'X' },
        ...(applicationAuth ? { applicationAuth } : {}),
        operations: { spaces: SPACES },
      }),
    );
    const fixture = TestBed.createComponent(OperationSectionComponent);
    fixture.componentRef.setInput('operation', 'spaces');
    fixture.componentRef.setInput('part', 'request');
    fixture.detectChanges();
    const box = () =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('mat-checkbox input');
    const value = () => store.valueAt(['operations', 'spaces', 'publicAccess']);
    return { fixture, store, box, value };
  }

  it('marks an API as open on purpose, and writes nothing when it is not', () => {
    const { fixture, box, value } = create();
    expect(box()!.checked).toBe(false);

    box()!.click();
    fixture.detectChanges();
    expect(value()).toBe(true);
    expect(box()!.checked).toBe(true);

    box()!.click();
    expect(value()).toBeUndefined();
  });

  it('does not ask when no business API needs a login', () => {
    expect(create({ type: 'NONE' }).box()).toBeNull();
  });

  it('shows the responses of an API that accepts requests for later as complete', () => {
    const { fixture, store } = create();
    const responses = () =>
      [...(fixture.nativeElement as HTMLElement).querySelectorAll('kronos-setup-panel')]
        .find((panel) => panel.textContent.includes('Responses: what they mean'))!
        .textContent.replace(/\s+/g, ' ');
    const deposit = (as: string) => ({
      method: 'POST',
      path: '/deposits',
      correlation: { from: 'request' },
      outcomes: [{ as, status: [202] }],
    });
    fixture.componentRef.setInput('operation', 'deposit');

    store.set(['operations', 'deposit'], deposit('PENDING'));
    fixture.detectChanges();
    expect(responses()).toContain('Complete');

    store.set(['operations', 'deposit'], deposit('CAPACITY_ERROR'));
    fixture.detectChanges();
    expect(responses()).toContain('1 to do');
  });

  it('needs the ID of an API that accepts requests for later, and only recommends it otherwise', () => {
    const { fixture, store } = create();
    const section = () =>
      [...(fixture.nativeElement as HTMLElement).querySelectorAll('kronos-setup-panel')]
        .find((panel) => panel.textContent.includes('Deposit ID'))!
        .textContent.replace(/\s+/g, ' ');
    const deposit = (as: string, id: object) => {
      store.set(['operations', 'deposit'], {
        method: 'POST',
        path: '/deposits',
        outcomes: [{ as, status: [200] }],
        ...id,
      });
      fixture.detectChanges();
    };
    fixture.componentRef.setInput('operation', 'deposit');
    fixture.componentRef.setInput('part', 'id');

    deposit('PENDING', { correlation: { from: 'request' } });
    expect(section()).toContain('Deposit ID (required)');
    expect(section()).toContain('Complete');
    expect(section()).not.toContain('Without one');

    deposit('PENDING', {});
    expect(section()).toContain('1 to do');

    deposit('SUCCESS', {});
    expect(section()).toContain('Deposit ID (recommended)');
    expect(section()).toContain('Optional');
    expect(section()).toContain('Without one, it matches by user');
  });
});

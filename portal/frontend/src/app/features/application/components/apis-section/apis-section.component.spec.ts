import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ConfigurationStore } from '../../services/configuration.store';
import { ApisSectionComponent } from './apis-section.component';

describe('ApisSectionComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<ApisSectionComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    store = TestBed.inject(ConfigurationStore);
  });

  function show(api?: string): void {
    fixture = TestBed.createComponent(ApisSectionComponent);
    fixture.componentRef.setInput('api', api);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  }

  function states(): string[] {
    return [...element.querySelectorAll('.api')].map(
      (card) =>
        `${card.querySelector('h3')?.textContent?.trim()}: ${card.getAttribute('data-done')}`,
    );
  }

  it('shows a new application as not described, and opening an API changes nothing', () => {
    store.startNew();
    const before = store.text();
    const dirty = store.dirty();

    show();
    expect(states()).toEqual([
      'Reserve a space: false',
      'View the spaces: false',
      'Deposit money: false',
    ]);
    expect(element.textContent).toContain('Not described yet');

    show('reserve');
    show('deposit');
    expect(store.text()).toBe(before);
    expect(store.dirty()).toBe(dirty);
  });

  it('does not count a request as complete while a required response case is missing', () => {
    store.start(
      JSON.stringify({
        operations: {
          reserve: {
            method: 'POST',
            path: '/reservations',
            body: { space: '{{space.spaceId}}' },
            outcomes: [{ as: 'SUCCESS', status: [201] }],
          },
        },
      }),
    );
    const before = store.text();
    const dirty = store.dirty();

    show();
    show('reserve');
    show();

    const reserve = element.querySelector('.api')!;
    expect(reserve.getAttribute('data-done')).toBe('false');
    expect(reserve.textContent).toContain('1 to do');
    expect(reserve.textContent).toContain('POST');
    expect(store.text()).toBe(before);
    expect(store.dirty()).toBe(dirty);
  });
});

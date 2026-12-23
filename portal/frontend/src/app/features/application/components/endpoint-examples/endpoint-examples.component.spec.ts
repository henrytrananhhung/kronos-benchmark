import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { IntegrationExample } from '~/shared/models/application.model';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { EndpointExamplesComponent } from './endpoint-examples.component';

function example(values: Partial<IntegrationExample>): IntegrationExample {
  return {
    call: 'seed',
    section: null,
    variant: null,
    path: '/api/seed',
    request: '{"request":1}',
    answer: '{}',
    completeAnswer: null,
    ...values,
  };
}

const EXAMPLES = [
  example({ answer: '{"short":"with login"}', completeAnswer: '{"complete":"with login"}' }),
  example({
    variant: 'no-login',
    answer: '{"short":"no login"}',
    completeAnswer: '{"complete":"no login"}',
  }),
  example({ call: 'audit', section: 'status', answer: '{"settled":true}' }),
  example({ call: 'audit', section: 'operations', answer: '{"operations":"none"}' }),
  example({
    call: 'audit',
    section: 'operations',
    variant: 'asynchronous',
    answer: '{"operations":"two"}',
  }),
];

describe('EndpointExamplesComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<EndpointExamplesComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(ConfigurationStore);
  });

  function show(call: 'seed' | 'audit' | 'cleanup', inputs: Record<string, unknown> = {}): void {
    fixture = TestBed.createComponent(EndpointExamplesComponent);
    fixture.componentRef.setInput('call', call);
    Object.entries(inputs).forEach(([name, value]) => fixture.componentRef.setInput(name, value));
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .match(({ method }) => method === 'GET')
      .forEach((request) => request.flush(EXAMPLES));
    fixture.detectChanges();
  }

  function choose(text: string): void {
    [...element.querySelectorAll<HTMLButtonElement>('mat-button-toggle button')]
      .find((button) => button.textContent.trim() === text)!
      .click();
    fixture.detectChanges();
  }

  function blocks(): string[] {
    return [...element.querySelectorAll('kronos-copy-block h4')].map((title) => title.textContent);
  }

  it('shows the standard address and headers when no application is open', () => {
    show('seed');

    expect(element.textContent).toContain('POST https://parking.example.com/api/seed');
    expect(element.textContent).toContain('Authorization: Bearer <management key>');
    expect(element.textContent).toContain('X-Kronos-Contract-Version: 1');
  });

  it('shows the address, path and header of the open application', () => {
    store.start(
      JSON.stringify({
        application: { baseUrl: 'http://team-x/' },
        managementPaths: { audit: '/internal/audit' },
        managementAuth: { type: 'API_KEY', header: 'X-Bench' },
      }),
    );
    show('audit');

    expect(element.textContent).toContain('POST http://team-x/internal/audit');
    expect(element.textContent).toContain('X-Bench: <management key>');
    expect(element.textContent).not.toContain('Authorization');
  });

  it('shows no key without management authentication, and keeps the other headers', () => {
    store.start('{"managementAuth":{"type":"NONE"}}');
    show('cleanup');

    expect(element.textContent).not.toContain('<management key>');
    expect(element.textContent).toContain('X-Kronos-Contract-Version: 1');
    expect(element.textContent).toContain('no header carries a key');
  });

  it('calls a shortened response shortened, and offers the complete one', () => {
    show('seed');

    expect(blocks()).toContain('JSON response body, HTTP 200. Shortened: one user and one space');
    expect(blocks()).toContain('Complete, valid response to this request: 50 users and 80 spaces');
    expect(element.textContent).toContain('{"short":"with login"}');
    // A long text stays closed. It can be copied without opening it.
    expect(element.textContent).not.toContain('{"complete":"with login"}');
  });

  it('starts with the response that fits the login of the application, and lets people change it', () => {
    store.start('{"applicationAuth":{"type":"NONE"}}');
    show('seed');
    expect(element.textContent).toContain('{"short":"no login"}');

    choose('Business APIs with a login');

    expect(element.textContent).toContain('{"short":"with login"}');
    expect(element.textContent).not.toContain('{"short":"no login"}');
  });

  it('shows each section of the audit with its cases and fields', () => {
    show('audit', { explained: true });
    expect(element.textContent).toContain('{"settled":true}');
    expect(blocks()).toContain('JSON response body, HTTP 200');

    choose('operations');
    expect(element.textContent).toContain('{"operations":"none"}');

    choose('Asynchronous application');
    expect(element.textContent).toContain('{"operations":"two"}');
    expect(element.querySelectorAll('kronos-field-table')).toHaveLength(2);
  });

  it('can show only one direction', () => {
    show('seed', { show: 'request' });
    expect(blocks()).toEqual(['HTTP request: address and headers', 'JSON request body']);

    show('seed', { show: 'response' });
    expect(blocks()).toHaveLength(2);
    expect(element.textContent).not.toContain('POST ');
  });
});

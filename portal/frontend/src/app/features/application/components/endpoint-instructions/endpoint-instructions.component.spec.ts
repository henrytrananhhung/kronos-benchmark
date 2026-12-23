import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { EndpointInstructionsComponent } from './endpoint-instructions.component';

describe('EndpointInstructionsComponent', () => {
  function show(configuration: object): string {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    TestBed.inject(ConfigurationStore).start(JSON.stringify(configuration));
    const fixture = TestBed.createComponent(EndpointInstructionsComponent);
    fixture.componentRef.setInput('call', 'seed');
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .match(() => true)
      .forEach((request) =>
        request.flush([
          {
            call: 'seed',
            section: null,
            variant: null,
            path: '/api/seed',
            request: '{}',
            answer: '{}',
            completeAnswer: null,
          },
        ]),
      );
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent;
  }

  it('asks for a login of every user by default', () => {
    expect(show({})).toContain('a login that works until credentialsValidUntil');
  });

  it('asks for no login when the business APIs need none', () => {
    const text = show({ applicationAuth: { type: 'NONE' } });

    expect(text).toContain('leave out "headers" and "credentialsExpireAt"');
    expect(text).not.toContain('a login that works until');
  });

  it.each([
    [{}, 'Authorization: Bearer <management key>'],
    [{ type: 'BEARER' }, 'Authorization: Bearer <management key>'],
    [{ type: 'API_KEY', header: 'X-Bench' }, 'X-Bench: <management key>'],
    [{ type: 'NONE' }, null],
  ])('shows the headers that Kronos really sends (%o)', (managementAuth, keyHeader) => {
    const text = show({ managementAuth });

    expect(text).toContain('X-Kronos-Contract-Version: 1');
    expect(text).toContain('Content-Type: application/json');
    if (keyHeader) {
      expect(text).toContain(keyHeader);
    } else {
      expect(text).not.toContain('<management key>');
      expect(text).not.toContain('Authorization');
    }
  });
});

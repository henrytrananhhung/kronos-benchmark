import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfigurationStore } from '../../services/configuration.store';
import { EndpointInstructionsComponent } from './endpoint-instructions.component';

describe('EndpointInstructionsComponent', () => {
  function show(configuration: object): string {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(ConfigurationStore).start(JSON.stringify(configuration));
    const fixture = TestBed.createComponent(EndpointInstructionsComponent);
    fixture.componentRef.setInput('call', 'seed');
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .match(() => true)
      .forEach((request) => request.flush([]));
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent!;
  }

  it('asks for a login of every user by default', () => {
    expect(show({})).toContain('a login that works until credentialsValidUntil');
  });

  it('asks for no login when the business APIs need none', () => {
    const text = show({ applicationAuth: { type: 'NONE' } });

    expect(text).toContain('leave out "headers" and "credentialsExpireAt"');
    expect(text).not.toContain('a login that works until');
  });
});

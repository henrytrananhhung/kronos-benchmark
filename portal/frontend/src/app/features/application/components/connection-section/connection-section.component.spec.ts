import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ConfigurationStore } from '../../services/configuration.store';
import { ConnectionSectionComponent } from './connection-section.component';

describe('ConnectionSectionComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<ConnectionSectionComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(ConfigurationStore);
    store.start(
      '{"application":{"id":"x1","baseUrl":"http://localhost:3000"},"managementAuth":{"type":"BEARER"}}',
      [],
    );
    fixture = TestBed.createComponent(ConnectionSectionComponent);
    fixture.detectChanges();
  });

  function type(selector: string, value: string): void {
    const field = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  it('writes only paths that differ from the standard', () => {
    type('[placeholder="/api/seed"]', 'internal/seed');
    expect(store.valueAt(['managementPaths'])).toEqual({ seed: '/internal/seed' });

    type('[placeholder="/api/seed"]', '');
    expect(store.valueAt(['managementPaths'])).toBeUndefined();
  });

  it('explains localhost, which is a common mistake', () => {
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('host.docker.internal');
  });

  it('sends the key on its own, empties the field and never writes it into the configuration', () => {
    const key = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      'input[type="password"]',
    )!;
    expect(key.disabled).toBe(true);
    store.summary.set({
      id: 'x1',
      name: 'X',
      baseUrl: 'http://localhost:3000',
      updatedAt: '',
      valid: true,
      keySaved: false,
    });
    fixture.detectChanges();

    key.value = 'my-secret-key';
    key.form!.dispatchEvent(new Event('submit'));

    const request = TestBed.inject(HttpTestingController).expectOne(
      '/api/applications/x1/management-key',
    );
    expect(request.request.body).toEqual({ key: 'my-secret-key' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    expect(key.value).toBe('');
    expect(store.text()).not.toContain('my-secret-key');
    expect(store.summary()?.keySaved).toBe(true);
  });
});

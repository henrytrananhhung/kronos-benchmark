import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { summaryOf } from '~/shared/testing/application-summary';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SetupFlow } from '~/features/application/services/setup-flow.service';
import { ConnectionSectionComponent } from './connection-section.component';

describe('ConnectionSectionComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<ConnectionSectionComponent>;
  let element: HTMLElement;

  function show(configuration: string): void {
    store.start(configuration);
    fixture = TestBed.createComponent(ConnectionSectionComponent);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    store = TestBed.inject(ConfigurationStore);
  });

  function type(selector: string, value: string, event = 'input'): void {
    const field = element.querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event(event));
    fixture.detectChanges();
  }

  function click(name: string): void {
    const buttons = [...element.querySelectorAll('button')];
    buttons.find((button) => button.textContent.trim() === name)!.click();
    fixture.detectChanges();
  }

  function open(heading: string): void {
    const buttons = [...element.querySelectorAll<HTMLButtonElement>('h3 button')];
    buttons.find((button) => button.textContent.trim().startsWith(heading))!.click();
    fixture.detectChanges();
  }

  it('opens the first section with something left to do, and shows the others as summaries', () => {
    show('{"application":{"id":"team-x","name":"Team X","baseUrl":"http://team-x"}}');

    const expanded = [...element.querySelectorAll('h3 button[aria-expanded="true"]')];
    expect(expanded.map((button) => button.textContent)).toEqual([
      expect.stringContaining('Authentication'),
    ]);
    expect(element.textContent).toContain('Team X · http://team-x');
    expect(element.textContent).toContain('Key missing');
    expect(element.querySelector('[placeholder="/api/seed"]')).toBeNull();

    open('Application');
    expect(element.querySelector('input[type="password"]')).toBeNull();
    expect(element.querySelector('input[type="url"]')).not.toBeNull();
  });

  it('makes the ID from the name and avoids the ID of another application', () => {
    TestBed.inject(SetupFlow).saved.set([summaryOf({ id: 'citypark' })]);
    show('{"application":{}}');

    type('[placeholder="CityPark"]', 'City');
    expect(store.textAt(['application', 'id'])).toBe('city');
    type('[placeholder="CityPark"]', 'CityPark');
    expect(store.textAt(['application', 'id'])).toBe('citypark2');
  });

  it('keeps the ID of a saved application when its name changes', () => {
    show('{"application":{"id":"team-x","name":"Team X"}}');
    store.summary.set(summaryOf());

    type('[placeholder="CityPark"]', 'Another name');

    expect(store.valueAt(['application'])).toEqual({ id: 'team-x', name: 'Another name' });
  });

  it('writes only paths that differ from the standard', () => {
    show('{"application":{}}');
    open('Paths of Seed, Audit and Cleanup');

    type('[placeholder="/api/seed"]', 'internal/seed', 'change');
    expect(store.valueAt(['managementPaths'])).toEqual({ seed: '/internal/seed' });

    type('[placeholder="/api/seed"]', '', 'change');
    expect(store.valueAt(['managementPaths'])).toBeUndefined();
  });

  it('explains localhost, which is a common mistake, and corrects it on request', () => {
    show('{"application":{"baseUrl":"http://localhost:3000/v1"}}');

    click('Use host.docker.internal');

    expect(store.textAt(['application', 'baseUrl'])).toBe('http://host.docker.internal:3000/v1');
  });

  it('keeps https when it corrects localhost, and says that a development certificate is refused', () => {
    show('{"application":{"baseUrl":"https://localhost:8443/v1"}}');
    expect(element.textContent).toContain('no self-signed or development certificate');

    click('Use host.docker.internal');

    expect(store.textAt(['application', 'baseUrl'])).toBe('https://host.docker.internal:8443/v1');
    expect(element.textContent).toContain('no self-signed or development certificate');
  });

  it('suggests https, and warns about certificates only for an https address of this computer', () => {
    for (const address of [
      'https://parking-test.example.com',
      'http://host.docker.internal:9000',
      'http://parking-test.example.com',
    ]) {
      show(`{"application":{"baseUrl":"${address}"}}`);
      expect(element.textContent).not.toContain('no self-signed or development certificate');
      expect(element.textContent).toContain('follows no redirect');
      expect(
        element.querySelector('[placeholder="https://parking-test.example.com"]'),
      ).not.toBeNull();
      expect(element.textContent).toContain('Use https:// when your application offers it');
    }
  });

  it('sends the key on its own and never writes it into the configuration', () => {
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    show('{"application":{"id":"team-x","name":"Team X","baseUrl":"http://team-x"}}');
    type('input[type="password"]', 'my-secret-key');

    click('Continue: Test data');

    const saving = http.expectOne('/api/applications/team-x');
    expect(JSON.stringify(saving.request.body)).not.toContain('my-secret-key');
    saving.flush({ summary: summaryOf({ keySaved: false }), configuration: store.text() });
    const request = http.expectOne('/api/applications/team-x/management-key');
    expect(request.request.body).toEqual({ key: 'my-secret-key' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: store.text() });
    fixture.detectChanges();

    expect(element.querySelector<HTMLInputElement>('input[type="password"]')!.value).toBe('');
    expect(element.textContent).toContain('A key is saved for this base URL');
    expect(navigate).toHaveBeenCalledWith(['/my-app/setup', 'test-data'], {
      queryParams: { app: 'team-x' },
    });
  });

  describe('without management authentication', () => {
    const SETUP =
      '{"application":{"id":"team-x","name":"Team X","baseUrl":"http://team-x"},"managementAuth":{"type":"NONE"}}';

    it('asks for no key and no header, and says what that means', () => {
      show(SETUP);
      open('Authentication');

      expect(element.querySelector('input[type="password"]')).toBeNull();
      expect(element.querySelector('[placeholder="X-Benchmark-Key"]')).toBeNull();
      expect(element.textContent).toContain('Kronos adds no authentication header');
      expect(element.textContent).toContain('X-Kronos-Contract-Version');
      expect(element.textContent).toContain('isolated test environment');
      expect(element.textContent).not.toContain('Key missing');
      expect(element.textContent).not.toContain('Kronos sends this header');
    });

    it('forgets a typed key and never sends it', () => {
      const http = TestBed.inject(HttpTestingController);
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      show('{"application":{"id":"team-x","name":"Team X","baseUrl":"http://team-x"}}');
      type('input[type="password"]', 'my-secret-key');

      store.chooseManagementAuth('NONE');
      fixture.detectChanges();
      click('Continue: Test data');

      const saving = http.expectOne('/api/applications/team-x');
      expect(JSON.parse(store.text())).toMatchObject({ managementAuth: { type: 'NONE' } });
      saving.flush({
        summary: summaryOf({ keyNeeded: false, keySaved: false }),
        configuration: store.text(),
      });
      http.expectNone('/api/applications/team-x/management-key');
      expect(store.dirty()).toBe(false);
    });

    it('keeps a stored key, says so, and uses it again after changing back', () => {
      show('{"application":{"id":"team-x","baseUrl":"http://team-x"}}');
      store.summary.set(summaryOf());
      store.chooseManagementAuth('NONE');
      fixture.detectChanges();
      if (!element.querySelector('mat-select')) {
        open('Authentication');
      }
      expect(element.textContent).toContain('stays stored, and is not sent');

      store.chooseManagementAuth('BEARER');
      fixture.detectChanges();

      expect(element.textContent).toContain('A key is saved for this base URL');
      expect(store.keyReady()).toBe(true);
    });
  });

  it('asks for the key again when the address changes', () => {
    show('{"application":{"id":"team-x","baseUrl":"http://team-x"}}');
    store.summary.set(summaryOf());
    fixture.detectChanges();
    expect(element.textContent).not.toContain('Enter the key again');

    type('input[type="url"]', 'http://other');

    expect(element.textContent).toContain('Enter the key again');
    expect(element.textContent).toContain('enter the key again for the new base URL');
  });
});

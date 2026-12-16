import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ConfigurationStore } from '../services/configuration.store';
import { ApplicationPageComponent } from './application-page.component';

const SUMMARY = {
  id: 'team-x',
  name: 'Team X',
  baseUrl: 'http://team-x',
  updatedAt: '2026-12-16T00:00:00Z',
  valid: true,
  keySaved: false,
};
const text = (id: string, name: string) => JSON.stringify({ application: { id, name } });

describe('ApplicationPageComponent', () => {
  let http: HttpTestingController;
  let store: ConfigurationStore;
  let fixture: ComponentFixture<ApplicationPageComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(ConfigurationStore);
    fixture = TestBed.createComponent(ApplicationPageComponent);
    http.expectOne('/api/applications').flush([SUMMARY]);
    http
      .expectOne('/api/examples')
      .flush([{ id: 'standard', name: 'Standard', configuration: text('example', 'Example') }]);
    fixture.detectChanges();
  });

  function click(name: string): void {
    const buttons = [...document.querySelectorAll('button')];
    buttons.find((button) => button.textContent.trim().startsWith(name))!.click();
    fixture.detectChanges();
  }

  it('opens the saved application', () => {
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: SUMMARY, configuration: text('team-x', 'Team X') });

    expect(store.textAt(['application', 'name'])).toBe('Team X');
  });

  it('keeps an example when the saved application is still loading', () => {
    const late = http.expectOne('/api/applications/team-x');
    click('New');
    click('From example: Standard');

    expect(late.cancelled).toBe(true);
    expect(store.textAt(['application', 'name'])).toBe('Example');
  });

  it('asks before it replaces another saved application', () => {
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: SUMMARY, configuration: text('team-x', 'Team X') });
    click('New');
    click('From example: Standard');
    store.set(['application', 'id'], 'team-x');
    fixture.detectChanges();
    click('Save');

    http.expectNone({ method: 'PUT' });
    expect(document.body.textContent).toContain('"Team X" is already saved with the ID team-x.');
  });
});

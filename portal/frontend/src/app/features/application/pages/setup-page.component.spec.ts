import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { summaryOf } from '~/shared/testing/application-summary';
import { Confirmation } from '~/shared/components/confirmation-dialog/confirmation-dialog.component';
import { provideConfirmation } from '~/shared/testing/confirmation';
import { ConfigurationStore } from '../services/configuration.store';
import { SetupFlow } from '../services/setup-flow.service';
import { SetupPageComponent } from './setup-page.component';

const text = (id: string, name: string) => JSON.stringify({ application: { id, name } });

describe('SetupPageComponent', () => {
  let http: HttpTestingController;
  let store: ConfigurationStore;
  let fixture: ComponentFixture<SetupPageComponent>;
  let element: HTMLElement;
  let navigate: ReturnType<typeof vi.spyOn>;
  let confirmed: boolean;
  let asked: Confirmation[];

  beforeEach(() => {
    confirmed = true;
    asked = [];
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        provideConfirmation(() => confirmed, asked),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(ConfigurationStore);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  function show(step: string, app?: string): void {
    fixture = TestBed.createComponent(SetupPageComponent);
    fixture.componentRef.setInput('step', step);
    fixture.componentRef.setInput('app', app);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.match('/api/applications').forEach((request) => request.flush([summaryOf()]));
  }

  function click(name: string): void {
    const buttons = [...document.querySelectorAll('button')];
    buttons.find((button) => button.textContent.trim() === name)!.click();
    fixture.detectChanges();
  }

  it('opens the application of the address', () => {
    show('connection', 'team-x');
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: text('team-x', 'Team X') });
    fixture.detectChanges();

    expect(element.querySelector('h1')!.textContent).toContain('Team X');
    expect(element.textContent).toContain('Saved');
  });

  it('says when the application of the address does not exist', () => {
    show('connection', 'gone');
    http.expectOne('/api/applications/gone').flush(
      { code: 'NOT_FOUND', message: 'There is no application "gone".' },
      {
        status: 404,
        statusText: 'Not Found',
      },
    );
    fixture.detectChanges();

    expect(element.textContent).toContain('There is no application "gone".');
    expect(store.opened()).toBe(false);
  });

  it('goes back to the start when nothing is open', () => {
    show('connection');

    expect(navigate).toHaveBeenCalledWith(['/my-app']);
  });

  it('shows no step of an untouched application as complete', () => {
    store.startNew();
    show('connection');

    expect(element.querySelector('nav[aria-label="Steps of the setup"]')).not.toBeNull();
    expect(element.textContent).not.toContain('Complete');
  });

  it('needs a name before it can save, and forgets the message in another step', () => {
    store.startNew();
    show('connection');
    click('Continue: Test data');
    expect(element.textContent).toContain('Enter a name for your application first');
    http.expectNone(({ method }) => method === 'PUT');

    fixture.componentRef.setInput('step', 'review');
    fixture.detectChanges();
    expect(element.textContent).not.toContain('Enter a name for your application first');
  });

  it('asks before it replaces another saved application', () => {
    confirmed = false;
    store.start(text('team-x', 'New one'));
    show('connection');

    click('Continue: Test data');

    expect(asked.map(({ text }) => text)).toEqual([
      '“Team X” is already saved with the ID team-x.',
    ]);
    http.expectNone(({ method }) => method === 'PUT');
  });

  it('stays in the step when saving fails', () => {
    store.start(text('other', 'Other'));
    show('connection');
    click('Continue: Test data');
    http
      .expectOne({ method: 'PUT', url: '/api/applications/other' })
      .flush({ code: 'X', message: 'The disk is full.' }, { status: 500, statusText: 'Error' });
    fixture.detectChanges();

    expect(element.textContent).toContain('The disk is full.');
    expect(navigate).not.toHaveBeenCalled();
    expect(store.dirty()).toBe(true);
  });

  it('offers the saved version when somebody else has saved in the meantime', () => {
    const open = () =>
      http
        .expectOne({ method: 'GET', url: '/api/applications/team-x' })
        .flush({ summary: summaryOf(), configuration: text('team-x', 'Team X') });
    show('connection', 'team-x');
    open();
    store.set(['application', 'name'], 'Mine');
    fixture.detectChanges();
    click('Continue: Test data');
    http
      .expectOne({ method: 'PUT', url: '/api/applications/team-x' })
      .flush(
        { code: 'CHANGED_ELSEWHERE', message: 'Changed somewhere else.' },
        { status: 412, statusText: 'Precondition Failed' },
      );
    fixture.detectChanges();
    expect(element.textContent).toContain('Changed somewhere else.');
    expect(store.textAt(['application', 'name'])).toBe('Mine');

    confirmed = false;
    click('Open the saved version');
    http.expectNone('/api/applications/team-x');
    expect(store.textAt(['application', 'name'])).toBe('Mine');
  });

  it('warns before the tab is closed only when something is not saved', () => {
    const leave = () => {
      const event = new Event('beforeunload', { cancelable: true });
      window.dispatchEvent(event);
      return event.defaultPrevented;
    };
    show('connection', 'team-x');
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: text('team-x', 'Team X') });
    expect(leave()).toBe(false);

    store.set(['application', 'name'], 'Changed');

    expect(leave()).toBe(true);
  });

  describe('with "Manage"', () => {
    function open(): void {
      show('connection', 'team-x');
      http
        .expectOne({ method: 'GET', url: '/api/applications/team-x' })
        .flush({ summary: summaryOf(), configuration: text('team-x', 'Team X') });
      fixture.detectChanges();
      click('Manage');
    }

    /** The page acts on a choice when the dialog is closed. */
    async function choose(name: string): Promise<void> {
      click(name);
      await vi.waitFor(() => expect(document.querySelector('mat-dialog-container')).toBeNull());
      fixture.detectChanges();
    }

    it('offers for a saved application what the list of applications offers', () => {
      open();
      const dialog = document.querySelector('mat-dialog-container')!;
      expect(dialog.textContent).toContain('Manage “Team X”');
      expect(dialog.textContent).toContain('Duplicate');
      expect(
        [...element.querySelectorAll('header button')].map((b) => b.textContent.trim()),
      ).toEqual(['Edit as JSON', 'Manage']);
    });

    it('exports the text on the screen, also when it is not saved', async () => {
      const exported = vi.spyOn(TestBed.inject(SetupFlow), 'exportOpen').mockReturnValue();
      open();
      store.set(['application', 'name'], 'Not saved');
      await choose('Export');

      expect(exported).toHaveBeenCalledOnce();
      http.expectNone({ method: 'GET', url: '/api/applications/team-x' });
    });

    it('goes back to My App after the application on the screen was deleted', async () => {
      open();
      await choose('Delete …');
      http.expectOne({ method: 'DELETE', url: '/api/applications/team-x' }).flush(null);

      expect(store.opened()).toBe(false);
      expect(navigate).toHaveBeenCalledWith(['/my-app']);
    });

    it('is not there before the first save, but the text can be exported', () => {
      store.startNew();
      show('connection');
      expect(
        [...element.querySelectorAll('header button')].map((b) => b.textContent.trim()),
      ).toEqual(['Edit as JSON', 'Export']);
    });
  });

  it('offers the JSON editor when the steps could lose something', () => {
    store.start('{"a":12345678901234567890}');
    show('connection');
    expect(element.querySelector('kronos-setup-steps')).toBeNull();

    click('Edit as JSON');

    expect(element.querySelector('kronos-json-editor')).not.toBeNull();
    expect(store.text()).toBe('{"a":12345678901234567890}');
  });
});

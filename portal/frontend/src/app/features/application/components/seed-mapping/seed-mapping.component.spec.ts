import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatSelectHarness } from '@angular/material/select/testing';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SeedMappingComponent } from './seed-mapping.component';

const ANSWER = {
  loginValidUntil: '2026-12-16T12:00:00Z',
  window: { isOpen: true, day: '2026-12-17', fee: 10 },
  slots: [{ ref: 12, label: 12 }],
  accounts: [{ id: 1001, car_id: 2001, accessToken: 'secret-login', balance: 100 }],
};
const RESPONSE = ['seed', 'response'];
const USERS = [...RESPONSE, 'users'];
const CUSTOM = {
  users: {
    items: '/accounts',
    userId: '/wrong',
    headers: { Authorization: { path: '/accessToken', prefix: 'Bearer ' } },
    data: { vehicleId: '/car_id', initialBalance: '/balance' },
  },
};

describe('SeedMappingComponent', () => {
  function create(response: object, answer: object | null = ANSWER) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const store = TestBed.inject(ConfigurationStore);
    store.start(JSON.stringify({ seed: { response } }));
    if (answer) {
      store.setSample('seed', JSON.stringify(answer));
    }
    const fixture = TestBed.createComponent(SeedMappingComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const loader: HarnessLoader = TestbedHarnessEnvironment.loader(fixture);
    const row = (name: string) =>
      [...element.querySelectorAll('[role="listitem"]')].find(
        (item) => item.querySelector('.name')?.textContent === name,
      )!;
    const click = (label: string) => {
      element.querySelector<HTMLElement>(`[aria-label="${label}"]`)!.click();
      fixture.detectChanges();
    };
    return { store, element, loader, row, click, fixture };
  }

  it('writes nothing before a suggestion is confirmed', () => {
    const { store, row, click } = create({});
    expect(row('List of users').textContent).toContain('accounts');
    expect(store.valueAt(RESPONSE)).toEqual({});

    click('Accept accounts for List of users');

    expect(store.valueAt(RESPONSE)).toEqual({ users: { items: '/accounts' } });
    expect(row('List of users').textContent).toContain('Confirmed');
    expect(row('User ID').textContent).not.toContain('Confirmed');
  });

  it('highlights only the fields that still need a choice, and explains a suggestion on request', () => {
    const { element, row, click } = create({ spaces: { items: '/slots' } });

    expect(row('Space number').classList).toContain('open');
    expect(row('List of users').classList).not.toContain('open');
    expect(row('List of users').textContent).not.toContain('Suggested because');

    click('Why accounts?');

    expect(row('List of users').textContent).toMatch(/Suggested \w/);
    expect(element.querySelectorAll('.open').length).toBeGreaterThan(0);
  });

  it('names the columns of every row for small screens', () => {
    const { row } = create(CUSTOM);

    const labels = [...row('List of users').querySelectorAll('.cell-label')].map(
      (label) => label.textContent,
    );
    expect(labels).toEqual(['Response field', 'Example value']);
  });

  it('has no button that accepts everything', () => {
    const { element } = create({});

    expect(element.textContent).not.toMatch(/accept all|use all/i);
  });

  it('asks for the list before the fields inside it', () => {
    const { row } = create({});

    expect(row('User ID').textContent).toContain('First choose the list of users');
  });

  it('asks instead of guessing when two fields look the same', () => {
    const { row } = create({ spaces: { items: '/slots' } });

    expect(row('Space number').textContent).toContain('“ref” and “label” are both 12');
    expect(row('Space number').textContent).not.toContain('Suggested');
  });

  it('suggests nothing from invented values', () => {
    const { element, row } = create({}, null);

    expect(element.textContent).not.toContain('Suggested');
    expect(row('Booking date').textContent).toContain('Paste a response body above');
  });

  it('shows connected fields with their values and says what is not in the answer', () => {
    const { element, row } = create(CUSTOM);

    expect(row('Opening balance').textContent).toContain('100');
    expect(row('User ID').textContent).toContain('not in the response body that you pasted');
    expect(element.textContent).toContain('Added so far: vehicleId = car_id');
  });

  it('changes a confirmed field, and keeps it when somebody goes back', () => {
    const { store, element, click, fixture } = create(CUSTOM);

    click('Change User ID');
    click('Do not change User ID');
    expect(store.valueAt([...USERS, 'userId'])).toBe('/wrong');

    click('Change User ID');
    const field = element.querySelector<HTMLInputElement>(
      '[aria-label="Response field for User ID"]',
    )!;
    field.value = 'id';
    field.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    expect(store.valueAt([...USERS, 'userId'])).toBe('/id');
  });

  it('describes the login in the words of HTTP and never shows it', async () => {
    const { store, element, loader, click } = create(CUSTOM);
    expect(element.textContent).toContain('Authorization: Bearer + accessToken');

    click('Change Login of the user');
    const select = await loader.getHarness(MatSelectHarness);
    await select.clickOptions({ text: 'Authorization: Bearer …' });
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Use this login')!
      .click();

    expect(store.valueAt([...USERS, 'headers'])).toEqual({
      Authorization: { path: '/accessToken', prefix: 'Bearer ' },
    });
    expect(document.body.textContent).not.toContain('secret-login');
  });

  it('asks for no login and no expiry when the business APIs need no login', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const store = TestBed.inject(ConfigurationStore);
    store.start(
      JSON.stringify({ applicationAuth: { type: 'NONE' }, seed: { response: { users: {} } } }),
    );
    store.setSample('seed', JSON.stringify(ANSWER));
    const fixture = TestBed.createComponent(SeedMappingComponent);
    fixture.detectChanges();
    const names = [...(fixture.nativeElement as HTMLElement).querySelectorAll('.name')].map(
      (name) => name.textContent,
    );

    expect(names).not.toContain('Login of the user');
    expect(names).not.toContain('Logins are valid until');
    expect(names).toContain('User ID');
  });
});

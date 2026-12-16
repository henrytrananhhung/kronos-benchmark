import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfigurationStore } from '../../services/configuration.store';
import { SeedMappingComponent } from './seed-mapping.component';

const ANSWER = {
  loginValidUntil: '2026-12-16T12:00:00Z',
  window: { isOpen: true, day: '2026-12-17', fee: 10 },
  slots: [{ ref: 12, label: 12 }],
  accounts: [{ id: 1001, car_id: 2001, accessToken: 'secret-login', balance: 100 }],
};
const USERS = ['seed', 'response', 'users'];

describe('SeedMappingComponent', () => {
  function create(seed: object | undefined, answer: object) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const store = TestBed.inject(ConfigurationStore);
    const reserve = { body: { vehicle: '{{user.data.vehicleId}}' } };
    store.start(JSON.stringify({ seed, operations: { reserve } }), [], JSON.stringify(answer));
    const fixture = TestBed.createComponent(SeedMappingComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const control = <T extends HTMLElement>(label: string) =>
      element.querySelector<T>(`[aria-label="${label}"]`)!;
    const change = (label: string, value: string) => {
      const field = control<HTMLInputElement>(label);
      field.value = value;
      field.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    };
    return { store, element, control, change };
  }

  function custom() {
    return create(
      {
        response: {
          users: {
            items: '/accounts',
            userId: '/id',
            headers: { Authorization: { path: '/accessToken' } },
            data: { vehicleId: '/wrong', initialBalance: '/balance' },
          },
        },
      },
      ANSWER,
    );
  }

  it('shows what is missing and where a value is used', () => {
    const { element } = custom();

    const row = [...element.querySelectorAll('tr')].find((line) =>
      line.querySelector('[aria-label="Field for vehicleId"]'),
    );
    expect(row?.textContent).toContain('not in the sample answer');
    expect(row?.textContent).toContain('Reservation (body: vehicle)');
  });

  it('connects a field and shows its value', () => {
    const { store, element, change } = custom();

    change('Field for vehicleId', 'car_id');

    expect(store.valueAt([...USERS, 'data', 'vehicleId'])).toBe('/car_id');
    expect(element.textContent).toContain('2001');
  });

  it('adds the space after Bearer, and never shows the login', () => {
    const { store, element, change } = custom();

    change('Text in front of the login', 'Bearer');

    expect(store.valueAt([...USERS, 'headers', 'Authorization', 'prefix'])).toBe('Bearer ');
    expect(element.textContent).not.toContain('secret-login');
  });

  it('only shows the standard format', () => {
    const { element } = create(undefined, {
      users: [{ userId: '1', headers: {}, data: { vehicleId: 5, initialBalance: 1 } }],
    });

    expect(element.querySelector('input')).toBeNull();
    expect(element.textContent).toContain('data.vehicleId');
  });
});

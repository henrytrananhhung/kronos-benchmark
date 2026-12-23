import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { LoginNeedComponent } from './login-need.component';

const WITH_LOGIN = {
  seed: {
    response: {
      users: {
        items: '/accounts',
        userId: '/id',
        headers: { Authorization: { path: '/accessToken', prefix: 'Bearer ' } },
        data: { initialBalance: '/balance' },
      },
      credentialsExpireAt: '/loginValidUntil',
    },
  },
  operations: { reserve: { headers: { 'X-Api-Version': '2' } } },
};

describe('LoginNeedComponent', () => {
  function create(configuration: object) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const store = TestBed.inject(ConfigurationStore);
    store.start(JSON.stringify(configuration));
    const fixture = TestBed.createComponent(LoginNeedComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const choose = (position: number) => {
      element.querySelectorAll<HTMLInputElement>('input[type="radio"]')[position].click();
      fixture.detectChanges();
    };
    return { store, element, choose };
  }

  it('treats a configuration without the choice as one with login, as before', () => {
    const { store, element } = create(WITH_LOGIN);

    expect(store.needsLogin()).toBe(true);
    expect(element.querySelectorAll<HTMLInputElement>('input[type="radio"]')[0].checked).toBe(true);
    expect(element.textContent).toContain(
      'How Seed, Audit and Cleanup are protected is a separate choice',
    );
  });

  it('removes the login mapping for No, keeps everything else, and restores the default for Yes', () => {
    const { store, choose } = create(WITH_LOGIN);

    choose(1);

    expect(store.valueAt(['applicationAuth'])).toEqual({ type: 'NONE' });
    expect(store.valueAt(['seed', 'response', 'users', 'headers'])).toBeUndefined();
    expect(store.valueAt(['seed', 'response', 'credentialsExpireAt'])).toBeUndefined();
    expect(store.valueAt(['seed', 'response', 'users', 'userId'])).toBe('/id');
    expect(store.valueAt(['operations', 'reserve', 'headers'])).toEqual({ 'X-Api-Version': '2' });
    expect(store.needsLogin()).toBe(false);

    choose(0);

    expect(store.valueAt(['applicationAuth'])).toBeUndefined();
    expect(store.needsLogin()).toBe(true);
  });

  it('does not touch how Seed, Audit and Cleanup are protected', () => {
    const managementAuth = { type: 'API_KEY', header: 'X-Bench' };
    const { store, choose } = create({ ...WITH_LOGIN, managementAuth });

    choose(1);
    expect(store.valueAt(['managementAuth'])).toEqual(managementAuth);
    choose(0);
    expect(store.valueAt(['managementAuth'])).toEqual(managementAuth);
  });

  it('works for the standard format, which has no response mapping', () => {
    const { store, choose } = create({ application: { id: 'team-x' } });

    choose(1);

    expect(store.valueAt([])).toEqual({
      application: { id: 'team-x' },
      applicationAuth: { type: 'NONE' },
    });
    expect(store.valueAt(['seed'])).toBeUndefined();
  });
});

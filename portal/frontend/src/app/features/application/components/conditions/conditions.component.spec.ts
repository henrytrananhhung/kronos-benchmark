import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { ConditionsComponent } from './conditions.component';

describe('ConditionsComponent', () => {
  function create(where: object, fields: object[] = []) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const store = TestBed.inject(ConfigurationStore);
    store.start(JSON.stringify({ where }));
    const fixture = TestBed.createComponent(ConditionsComponent);
    fixture.componentRef.setInput('path', ['where']);
    fixture.componentRef.setInput('before', 'and');
    fixture.componentRef.setInput('noun', 'condition');
    fixture.componentRef.setInput('fields', fields);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return { store, element, add: [...element.querySelectorAll('button')].at(-1)! };
  }

  it('adds a condition and keeps the ones that exist', () => {
    const { store, add } = create({ '/code': 'TAKEN' });

    add.click();

    expect(store.valueAt(['where'])).toEqual({ '/code': 'TAKEN', '/code2': 'OK' });
  });

  it('suggests a field of the sample answer that has no condition yet', () => {
    const { store, add } = create({ '/code': 1 }, [
      { pointer: '/code', value: 1 },
      { pointer: '/state', value: 'FREE' },
    ]);

    add.click();

    expect(store.valueAt(['where'])).toEqual({ '/code': 1, '/state': 'FREE' });
  });

  it('keeps the kind of a typed value, and removes the empty group at the end', () => {
    const { store, element } = create({ '/ok': 'x' });
    const values = element.querySelector<HTMLInputElement>('[aria-label^="Allowed values"]')!;
    values.value = 'true, "5"';
    values.dispatchEvent(new Event('change'));
    expect(store.valueAt(['where', '/ok'])).toEqual([true, '5']);

    element.querySelector<HTMLElement>('[aria-label="Remove the condition on /ok"]')!.click();
    expect(store.valueAt(['where'])).toBeUndefined();
  });
});

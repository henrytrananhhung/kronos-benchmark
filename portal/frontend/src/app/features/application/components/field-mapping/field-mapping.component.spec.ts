import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatSelectHarness } from '@angular/material/select/testing';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { FieldMappingComponent } from './field-mapping.component';

const BODY = ['operations', 'reserve', 'body'];

describe('FieldMappingComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<FieldMappingComponent>;
  let loader: HarnessLoader;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(ConfigurationStore);
    store.start(
      JSON.stringify({
        seed: { response: { users: { items: '/accounts', data: { vehicleId: '/car_id' } } } },
        operations: {
          reserve: {
            body: { car: { id: '{{user.data.vehicleId}}' }, day: '{{booking.date}}', urgent: true },
          },
        },
      }),
    );
    fixture = TestBed.createComponent(FieldMappingComponent);
    fixture.componentRef.setInput('path', BODY);
    fixture.componentRef.setInput('variables', [
      { name: 'user.data.vehicleId', sample: '2001' },
      { name: 'space.spaceId', sample: '12' },
      { name: 'operation.uuid', sample: '"0b9f"' },
    ]);
    fixture.detectChanges();
    loader = TestbedHarnessEnvironment.loader(fixture);
  });

  function field(label: string): HTMLInputElement {
    return (fixture.nativeElement as HTMLElement).querySelector(`[aria-label="${label}"]`)!;
  }

  it('shows the seed field and the sample value behind a nested field', () => {
    const text = (fixture.nativeElement as HTMLElement).textContent;

    expect(text).toContain('accounts[].car_id');
    expect(text).toContain('e.g. 2001');
  });

  it('writes the placeholder when another value is chosen', async () => {
    const select = await loader.getHarness(
      MatSelectHarness.with({ selector: '[aria-label="Value of id"]' }),
    );
    await select.clickOptions({ text: 'Space ID' });

    expect(store.valueAt([...BODY, 'car', 'id'])).toBe('{{space.spaceId}}');
  });

  it('keeps a value on the screen that is not offered', async () => {
    const select = await loader.getHarness(
      MatSelectHarness.with({ selector: '[aria-label="Value of day"]' }),
    );

    expect(await select.getValueText()).toBe('Booking date');
  });

  it('adds, renames and removes fields, and refuses a name that exists', () => {
    const add = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')].at(-1)!;
    add.click();
    expect(store.valueAt([...BODY, 'newField'])).toBe('');
    fixture.detectChanges();

    const names = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>(
      '[aria-label="Name of the field"]',
    );
    const last = names[names.length - 1];
    last.value = 'day';
    last.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('"day" exists already');

    last.value = 'lot';
    last.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(store.valueAt([...BODY, 'lot'])).toBe('');

    field('Remove lot').click();
    expect(store.valueAt([...BODY, 'lot'])).toBeUndefined();
  });

  it('does not remove the fields of a group without asking', async () => {
    const select = await loader.getHarness(
      MatSelectHarness.with({ selector: '[aria-label="Value of car"]' }),
    );
    await select.clickOptions({ text: 'Number' });

    expect(document.querySelector('mat-dialog-container')?.textContent).toContain(
      'Remove the fields inside?',
    );
    expect(store.valueAt([...BODY, 'car', 'id'])).toBe('{{user.data.vehicleId}}');
  });
});

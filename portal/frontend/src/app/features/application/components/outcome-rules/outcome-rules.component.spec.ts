import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatSelectHarness } from '@angular/material/select/testing';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { OutcomeRulesComponent } from './outcome-rules.component';

const RULES = ['operations', 'reserve', 'outcomes'];

describe('OutcomeRulesComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<OutcomeRulesComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(ConfigurationStore);
    store.start(
      JSON.stringify({
        operations: {
          reserve: {
            outcomes: [
              { as: 'SUCCESS', status: [201] },
              { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [409], where: { '/code': 'TAKEN' } },
            ],
          },
        },
      }),
    );
    fixture = TestBed.createComponent(OutcomeRulesComponent);
    fixture.componentRef.setInput('operation', 'reserve');
    fixture.detectChanges();
  });

  function control<T extends HTMLElement>(label: string): T {
    return (fixture.nativeElement as HTMLElement).querySelector<T>(`[aria-label="${label}"]`)!;
  }

  it('reads status codes and ignores everything else', () => {
    const field = control<HTMLInputElement>('Status codes of rule 1');
    field.value = '200, 201 and 200';
    field.dispatchEvent(new Event('change'));

    expect(store.valueAt([...RULES, '0', 'status'])).toEqual([200, 201]);
  });

  it('keeps conditions when the meaning changes, and removes a reason that does not fit', async () => {
    const select = await TestbedHarnessEnvironment.loader(fixture).getHarness(
      MatSelectHarness.with({ selector: '[aria-label="Meaning of rule 2"]' }),
    );
    expect(await select.getValueText()).toBe('Refused: the space is taken');

    await select.clickOptions({ text: 'Too much load' });

    expect(store.valueAt([...RULES, '1'])).toEqual({
      as: 'CAPACITY_ERROR',
      status: [409],
      where: { '/code': 'TAKEN' },
    });
  });

  it.each([
    [
      'reserve',
      [
        'Reserved',
        'Accepted, the final result follows later',
        'Refused: the space is taken',
        'Refused: already has a space',
        'Refused: not enough money',
        'Refused: booking is closed',
        'Refused: another reason',
        'Too much load',
      ],
    ],
    ['spaces', ['Spaces returned', 'Too much load']],
    [
      'deposit',
      [
        'Deposited',
        'Accepted, the final result follows later',
        'Refused: the space is taken',
        'Refused: already has a space',
        'Refused: not enough money',
        'Refused: booking is closed',
        'Refused: another reason',
        'Too much load',
      ],
    ],
  ])('offers the meanings that a response of "%s" can have', async (operation, meanings) => {
    store.start(
      JSON.stringify({
        operations: { [operation]: { outcomes: [{ as: 'SUCCESS', status: [200] }] } },
      }),
    );
    fixture.componentRef.setInput('operation', operation);
    const select = await TestbedHarnessEnvironment.loader(fixture).getHarness(
      MatSelectHarness.with({ selector: '[aria-label="Meaning of rule 1"]' }),
    );
    await select.open();

    const texts = (await select.getOptions()).map((option) => option.getText());
    expect((await Promise.all(texts)).filter((text) => text !== '')).toEqual(meanings);
  });

  it('changes the order, because the first fitting rule decides', () => {
    control('Move rule 2 up').click();

    expect(store.valueAt([...RULES, '0', 'reason'])).toBe('SPACE_TAKEN');
  });
});

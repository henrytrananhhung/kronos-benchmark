import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { PreviewsService } from '~/features/application/services/previews.service';
import { ResponseCasesComponent } from './response-cases.component';

const OUTCOMES = ['operations', 'reserve', 'outcomes'];

describe('ResponseCasesComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<ResponseCasesComponent>;
  let element: HTMLElement;

  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: PreviewsService,
          useValue: {
            create: () => of({ issues: [], management: {}, normalized: null, operations: {} }),
          },
        },
      ],
    });
    store = TestBed.inject(ConfigurationStore);
  });

  afterEach(() => vi.useRealTimers());

  async function show(outcomes: unknown[]): Promise<void> {
    store.start(
      JSON.stringify({ operations: { reserve: { method: 'POST', path: '/r', outcomes } } }),
    );
    fixture = TestBed.createComponent(ResponseCasesComponent);
    fixture.componentRef.setInput('operation', 'reserve');
    element = fixture.nativeElement as HTMLElement;
    await settle();
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(400);
    fixture.detectChanges();
  }

  function button(label: string): HTMLButtonElement {
    const found = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (candidate) =>
        candidate.getAttribute('aria-label') === label || candidate.textContent?.trim() === label,
    );
    if (!found) {
      throw new Error(`No button ${label}`);
    }
    return found;
  }

  async function enterStatus(text: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement>('input[placeholder="200"]')!;
    input.value = text;
    input.dispatchEvent(new Event('change'));
    await settle();
  }

  it('shows the required cases without writing anything, and opens the first one that is missing', async () => {
    await show([
      { as: 'SUCCESS', status: [201] },
      { as: 'CAPACITY_ERROR', status: [429, 503] },
    ]);
    const before = store.text();

    const labels = fixture.componentInstance.cards().map(({ label }) => label);
    expect(labels).toContain('Space already taken');
    expect(labels).not.toContain('Accepted later');
    expect(element.querySelector('input[placeholder="200"]')).not.toBeNull();
    expect(store.text()).toBe(before);
  });

  it('writes a case from its status code, before the rule for too much load', async () => {
    await show([
      { as: 'SUCCESS', status: [201] },
      { as: 'CAPACITY_ERROR', status: [429, 503] },
    ]);

    await enterStatus('409');

    expect(store.valueAt(OUTCOMES)).toEqual([
      { as: 'SUCCESS', status: [201] },
      { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [409] },
      { as: 'CAPACITY_ERROR', status: [429, 503] },
    ]);
  });

  it('only allows fields of the example as conditions once the status code is known', async () => {
    await show([{ as: 'SUCCESS', status: [201] }]);
    store.setCaseSample('reserve:REJECTED:SPACE_TAKEN', '{"code":"TAKEN"}');
    await settle();

    const box = () => element.querySelector<HTMLInputElement>('mat-checkbox input')!;
    expect(box().disabled).toBe(true);

    await enterStatus('409');
    box().click();
    await settle();

    expect(store.valueAt([...OUTCOMES, '1'])).toEqual({
      as: 'REJECTED',
      reason: 'SPACE_TAKEN',
      status: [409],
      where: { '/code': 'TAKEN' },
    });
  });

  it('warns when an earlier rule catches every response of a case, and moves it on request', async () => {
    await show([
      { as: 'SUCCESS', status: [201] },
      { as: 'REJECTED', reason: 'OTHER', status: [409] },
      { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [409], where: { '/code': ['TAKEN'] } },
    ]);
    button('Edit Space already taken').click();
    await settle();

    expect(element.textContent).toContain('Kronos checks “Refused for another reason” first');
    button('Check “Space already taken” first').click();
    await settle();

    expect(store.valueAt([...OUTCOMES, '1'])).toMatchObject({ reason: 'SPACE_TAKEN' });
    expect(store.valueAt([...OUTCOMES, '2'])).toMatchObject({ reason: 'OTHER' });
  });

  it('removes only the first rule of a case', async () => {
    await show([
      { as: 'SUCCESS', status: [201] },
      { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [409] },
    ]);
    button('Edit Space already taken').click();
    await settle();
    button('Remove this case').click();
    await settle();

    expect(store.valueAt(OUTCOMES)).toEqual([{ as: 'SUCCESS', status: [201] }]);
  });

  it('needs no final answer when the API accepts requests for later, and still offers to add one', async () => {
    await show([
      { as: 'PENDING', status: [202] },
      { as: 'CAPACITY_ERROR', status: [429, 503] },
    ]);

    expect(element.textContent).not.toContain('Needs your input');
    expect([...element.querySelectorAll('.case strong')].map((label) => label.textContent)).toEqual(
      ['Too much load', 'Accepted, the result follows later'],
    );
    expect(element.querySelector('.case.open')).toBeNull();
    expect(element.textContent).toContain('Add another case');
  });

  it('needs the final answers again when the API no longer accepts requests for later', async () => {
    await show([{ as: 'CAPACITY_ERROR', status: [429, 503] }]);

    expect(element.textContent.match(/Needs your input/g)).toHaveLength(2);
  });
});

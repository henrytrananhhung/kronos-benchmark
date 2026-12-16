import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { of } from 'rxjs';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { MatSelectHarness } from '@angular/material/select/testing';
import { ConfigurationStore } from '../../services/configuration.store';
import { PreviewsService } from '../../services/previews.service';
import { ValidationIssue } from '../../../../shared/models/validation-issue.model';
import { PasteRequestComponent } from './paste-request.component';

const BODY = ['seed', 'request', 'body'];
const VARIABLES = [
  { name: 'batch.id', sample: '"b-1"' },
  { name: 'seed.offset', sample: '0' },
];

describe('PasteRequestComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<PasteRequestComponent>;
  let loader: HarnessLoader;
  let element: HTMLElement;
  let confirmed: boolean;
  let asked: string[];
  let issues: ValidationIssue[];

  beforeEach(async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    confirmed = true;
    asked = [];
    issues = [];
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ConfirmationService,
          useValue: {
            ask: ({ title }: { title: string }) => {
              asked.push(title);
              return of(confirmed);
            },
          },
        },
        {
          provide: PreviewsService,
          useValue: {
            create: () =>
              of({
                issues,
                management: { seed: { headers: {}, variables: VARIABLES, problem: null } },
                normalized: null,
                operations: {},
              }),
          },
        },
      ],
    });
    store = TestBed.inject(ConfigurationStore);
    store.start('{"seed":{"request":{},"response":{}}}');
    fixture = TestBed.createComponent(PasteRequestComponent);
    loader = TestbedHarnessEnvironment.loader(fixture);
    element = fixture.nativeElement as HTMLElement;
    await settle();
  });

  afterEach(() => vi.useRealTimers());

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(400);
    fixture.detectChanges();
  }

  async function paste(body: object): Promise<void> {
    store.setPastedSeedRequest({ text: JSON.stringify(body), decisions: {} });
    await settle();
  }

  async function choose(field: string, option: RegExp): Promise<MatSelectHarness> {
    const select = await loader.getHarness(
      MatSelectHarness.with({ selector: `[aria-label="Value for ${field}"]` }),
    );
    await select.clickOptions({ text: option });
    await settle();
    return select;
  }

  it('leaves the configuration as it is until every value is decided', async () => {
    const before = store.text();
    await paste({ batch: 'demo-1', dry: false });
    const component = fixture.componentInstance;
    expect(component.note()).toBe('2 of 2 fields are not mapped yet');

    element.querySelector<HTMLElement>('[aria-label="Accept Test batch ID for batch"]')!.click();
    await settle();
    component.use(() => undefined);
    expect(component.ready()).toBe(false);
    expect(store.text()).toBe(before);

    await choose('dry', /Always the same/);
    expect(component.ready()).toBe(true);
    const done = vi.fn();
    component.use(done);

    expect(store.valueAt(BODY)).toEqual({ batch: '{{batch.id}}', dry: false });
    expect(done).toHaveBeenCalledOnce();
    expect(store.pastedSeedRequest().text).toBe('');
  });

  it('shows the pasted request compactly and hides the values of secrets', async () => {
    await paste({ batch: 'demo-1', apiToken: 'super-secret' });

    const compact = element.querySelector('.compact-json');
    expect(compact).not.toBeNull();
    expect(compact!.textContent).toBe('{"batch":"demo-1","apiToken":"•••"}');
    expect(element.textContent).not.toContain('super-secret');
  });

  it('offers no fixed value for a secret that was not kept in the browser', async () => {
    await paste({ apiToken: '••• not kept' });

    const select = await loader.getHarness(
      MatSelectHarness.with({ selector: '[aria-label="Value for apiToken"]' }),
    );
    await select.open();
    const [always] = await select.getOptions({ text: /Always the same/ });

    expect(await always.isDisabled()).toBe(true);
    expect(element.textContent).toContain('were not kept');
  });

  it('hides a secret and saves it only after a second look', async () => {
    confirmed = false;
    await paste({ apiToken: 'super-secret' });
    expect(element.querySelector('[role="list"]')!.textContent).not.toContain('super-secret');

    const select = await choose('apiToken', /Always the same/);

    expect(asked).toEqual(['Save this value in your setup?']);
    expect(store.pastedSeedRequest().decisions).toEqual({});
    // The refused choice must not stay on the screen.
    expect(await select.isEmpty()).toBe(true);
  });

  it('counts a text only when it contains a value and was confirmed', async () => {
    await paste({ label: 'demo' });
    await choose('label', /Text that contains/);
    const use = () =>
      [...element.querySelectorAll('button')].find(
        (button) => button.textContent.trim() === 'Use this text',
      )!;
    expect(use().disabled).toBe(true);

    const field = element.querySelector<HTMLInputElement>('[aria-label="Text for label"]')!;
    field.value = 'demo {{batch.id}}';
    field.dispatchEvent(new Event('input'));
    field.dispatchEvent(new Event('change'));
    await settle();
    expect(fixture.componentInstance.open()).toBe(1);

    use().click();
    await settle();
    expect(store.pastedSeedRequest().decisions).toEqual({ '/label': 'demo {{batch.id}}' });
  });

  it('is not ready while Java refuses the request', async () => {
    issues = [
      {
        severity: 'ERROR',
        location: '/seed/request/body/a',
        message: 'Refused',
        hint: null,
        missing: null,
      },
    ];
    await paste({ a: 1 });
    await choose('a', /Always the same/);

    expect(fixture.componentInstance.open()).toBe(0);
    expect(fixture.componentInstance.ready()).toBe(false);
    expect(element.textContent).toContain('Refused');
  });

  it('asks before it replaces another request', async () => {
    store.set(BODY, { old: 1 });
    confirmed = false;
    await paste({ a: 1 });
    await choose('a', /Always the same/);

    fixture.componentInstance.use(() => undefined);

    expect(asked).toEqual(['Replace the request of your Seed API?']);
    expect(store.valueAt(BODY)).toEqual({ old: 1 });
  });

  it('calls no application while somebody describes a request', async () => {
    await paste({ a: 1 });

    TestBed.inject(HttpTestingController).expectNone(() => true);
  });
});

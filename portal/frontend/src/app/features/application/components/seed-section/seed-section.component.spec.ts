import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { ConfigurationStore } from '../../services/configuration.store';
import { SeedSectionComponent } from './seed-section.component';

describe('SeedSectionComponent', () => {
  let store: ConfigurationStore;
  let fixture: ComponentFixture<SeedSectionComponent>;
  let element: HTMLElement;
  let confirmed: boolean;

  beforeEach(() => {
    confirmed = true;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ConfirmationService, useValue: { ask: () => of(confirmed) } },
      ],
    });
    store = TestBed.inject(ConfigurationStore);
  });

  function show(part?: string): void {
    fixture = TestBed.createComponent(SeedSectionComponent);
    fixture.componentRef.setInput('part', part);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  }

  function choose(label: string): void {
    const radio = [...element.querySelectorAll('mat-radio-button')].find((button) =>
      button.textContent.includes(label),
    )!;
    radio.querySelector('input')!.click();
    fixture.detectChanges();
  }

  function open(heading: string): void {
    const buttons = [...element.querySelectorAll<HTMLButtonElement>('h3 button')];
    buttons.find((button) => button.textContent.trim().startsWith(heading))!.click();
    fixture.detectChanges();
  }

  function expandedHeadings(): string[] {
    return [...element.querySelectorAll('h3 button[aria-expanded="true"]')].map(
      (button) =>
        button.querySelector('.heading')?.textContent?.trim() ?? button.textContent.trim(),
    );
  }

  it('chooses no format for a new application', () => {
    store.startNew();
    show();

    expect(element.querySelector('.mat-mdc-radio-checked')).toBeNull();
    expect(expandedHeadings()).toEqual([expect.stringContaining('Format of your Seed API')]);
    expect(element.textContent).toContain('Recommended');
    const next = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent.trim() === 'Next: Amounts',
    )!;
    expect(next.disabled).toBe(true);
    expect(store.valueAt(['seed'])).toBeUndefined();
  });

  it('adds both parts of an own format, so that they count as missing', () => {
    store.startNew();
    show();

    choose('Custom format');

    expect(store.valueAt(['seed'])).toEqual({ request: {}, response: {} });
    expect(element.textContent).toContain('Request mapping: what Kronos sends to your Seed API');
    expect(element.textContent).toContain('Response mapping: what your Seed API returns');
  });

  it.each([
    [true, undefined],
    [false, { request: { body: { a: 1 } } }],
  ])('asks before it removes a described format (confirmed: %s)', (answer, seed) => {
    confirmed = answer;
    store.start('{"money":{"unit":"MAJOR"},"seed":{"request":{"body":{"a":1}}}}');
    show();
    expect(expandedHeadings().join()).not.toContain('Format of your Seed API');
    open('Format of your Seed API');

    choose('Kronos standard format');

    expect(store.valueAt(['seed'])).toEqual(seed);
  });

  it('asks for an answer before it asks what the fields mean', () => {
    store.start('{"seed":{"request":{},"response":{}}}');
    show('answer');
    expect(element.querySelector('kronos-seed-mapping')).toBeNull();

    store.setSample('seed', '{"accounts":[{"id":1}]}');
    fixture.detectChanges();

    expect(element.querySelector('kronos-seed-mapping')).not.toBeNull();
  });

  it('never shows invented values as something that Kronos has read', () => {
    store.start('{"seed":{"request":{},"response":{"booking":{"date":"/day"}}}}');
    show('answer');

    expect(element.textContent).not.toContain('How Kronos reads your response');
  });

  it('offers the paste field, and never says "all mapped", while values of the answer are missing', () => {
    vi.useFakeTimers();
    try {
      store.start('{"seed":{"request":{},"response":{}}}');
      show('answer');
      TestBed.tick();
      vi.advanceTimersByTime(400);
      TestBed.inject(HttpTestingController)
        .match('/api/previews')
        .forEach((request) =>
          request.flush({
            issues: [
              {
                severity: 'ERROR',
                location: '/seed/response',
                message: 'The list of users is missing',
                hint: null,
                missing: '/seed/response/users',
              },
            ],
            management: {},
            normalized: null,
            operations: {},
          }),
        );
      fixture.detectChanges();

      expect(element.querySelector('kronos-seed-answer')).not.toBeNull();
      expect(element.textContent).not.toContain('All required values are mapped');
    } finally {
      vi.useRealTimers();
    }
  });
});

import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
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

  it('chooses no format for a new application', () => {
    store.startNew();
    show();

    expect(element.querySelector('.mat-mdc-radio-checked')).toBeNull();
    expect(element.textContent).toContain('Choose a format first');
    expect(store.valueAt(['seed'])).toBeUndefined();
  });

  it('adds both parts of an own format, so that they count as missing', () => {
    store.startNew();
    show();

    choose('My own format');

    expect(store.valueAt(['seed'])).toEqual({ request: {}, response: {} });
    expect(element.textContent).toContain('2. Request');
  });

  it.each([
    [true, undefined],
    [false, { request: { body: { a: 1 } } }],
  ])('asks before it removes a described format (confirmed: %s)', (answer, seed) => {
    confirmed = answer;
    store.start('{"money":{"unit":"MAJOR"},"seed":{"request":{"body":{"a":1}}}}');
    show();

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

    expect(element.textContent).not.toContain('What Kronos understood');
  });
});

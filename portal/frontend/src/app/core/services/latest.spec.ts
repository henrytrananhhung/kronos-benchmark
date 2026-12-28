import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { showRemembered } from './latest';

const latest = signal<string[] | null>(null);

@Component({ template: '' })
class PageComponent {
  readonly shown = signal<string[] | null>(null);

  constructor() {
    showRemembered(latest, this.shown);
  }
}

describe('showRemembered', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    latest.set(['known']);
  });

  afterEach(() => vi.useRealTimers());

  function open(): PageComponent {
    const fixture = TestBed.createComponent(PageComponent);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  it('shows the remembered answer after the page has been painted once', () => {
    const page = open();
    expect(page.shown()).toBeNull();

    vi.advanceTimersToNextFrame();
    expect(page.shown()).toEqual(['known']);
  });

  it.each([
    ['the new answer', ['new']],
    ['a refusal', null],
  ])('shows nothing remembered when %s was faster', (_, now) => {
    const page = open();
    latest.set(now);

    vi.advanceTimersToNextFrame();
    expect(page.shown()).toBeNull();
  });
});

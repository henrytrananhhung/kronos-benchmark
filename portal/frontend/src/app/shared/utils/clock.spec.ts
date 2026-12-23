import { DestroyableInjector, Injector, runInInjectionContext, Signal } from '@angular/core';
import { clock } from './clock';

describe('clock', () => {
  let injector: DestroyableInjector;
  let now: Signal<number>;

  beforeEach(() => {
    vi.useFakeTimers({ now: 5_000 });
    injector = Injector.create({ providers: [] });
    now = runInInjectionContext(injector, clock);
  });
  afterEach(() => vi.useRealTimers());

  it('knows the time at once and moves on every second', () => {
    expect(now()).toBe(5_000);
    vi.advanceTimersByTime(3_000);
    expect(now()).toBe(8_000);
  });

  it('stops with its owner', () => {
    injector.destroy();
    vi.advanceTimersByTime(3_000);
    expect(vi.getTimerCount()).toBe(0);
  });
});

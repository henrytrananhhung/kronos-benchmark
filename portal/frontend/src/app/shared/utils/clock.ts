import { Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { map, timer } from 'rxjs';

/** The time of the browser in milliseconds, new every second, for as long as the component that asks for it. */
export function clock(): Signal<number> {
  return toSignal(timer(0, 1_000).pipe(map(() => Date.now())), { initialValue: Date.now() });
}

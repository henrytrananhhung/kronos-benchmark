import { afterNextRender, Signal, WritableSignal } from '@angular/core';
import { MonoTypeOperatorFunction, tap } from 'rxjs';

/**
 * Remembers the last answer to a question, so that a page that is opened again shows it at once while it asks anew. A
 * question that failed or was refused leaves nothing behind.
 */
export function rememberIn<T>(latest: WritableSignal<T | null>): MonoTypeOperatorFunction<T> {
  return tap({ next: (answer) => latest.set(answer), error: () => latest.set(null) });
}

/**
 * Shows a remembered answer on a page, unless the new one or its refusal is there already. Call it while the page is
 * created. The page paints its heading first, so that a click on its tab shows at once: a long table or a form takes a
 * moment to draw.
 */
export function showRemembered<T>(latest: Signal<T | null>, shown: WritableSignal<T | null>): void {
  const remembered = latest();
  afterNextRender(() =>
    requestAnimationFrame(() => {
      if (latest() === remembered) {
        shown.set(remembered);
      }
    }),
  );
}

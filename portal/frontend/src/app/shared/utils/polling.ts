import { catchError, EMPTY, exhaustMap, filter, Observable, timer } from 'rxjs';

/**
 * Asks again and again, one question at a time: while an answer is open, nothing else is asked. A failed question gives no
 * value and is asked again at its next turn.
 *
 * @param options.first when to ask first, at once by default
 * @param options.when whether to ask at this turn, always by default
 */
export function poll<T>(
  millis: number,
  ask: () => Observable<T>,
  { first = 0, when = () => true }: { first?: number; when?: () => boolean } = {},
): Observable<T> {
  return timer(first, millis).pipe(
    filter(when),
    exhaustMap(() => ask().pipe(catchError(() => EMPTY))),
  );
}

import { Injectable } from '@angular/core';
import { PreloadingStrategy, Route } from '@angular/router';
import { catchError, EMPTY, Observable } from 'rxjs';

/**
 * Loads the code of the routes with `data: { preload: true }` after the first page, so that the first click on such a tab
 * does not wait for it. All other pages load theirs when they are opened. What fails here is asked again by the click.
 */
@Injectable({ providedIn: 'root' })
export class MainPagesPreloading implements PreloadingStrategy {
  preload(route: Route, load: () => Observable<unknown>): Observable<unknown> {
    return route.data?.['preload'] === true ? load().pipe(catchError(() => EMPTY)) : EMPTY;
  }
}

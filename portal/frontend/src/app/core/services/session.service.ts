import { HttpClient } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, Observable, of, shareReplay } from 'rxjs';
import { Session } from '~/shared/models/session.model';

@Injectable({ providedIn: 'root' })
export class SessionService {
  /** Asked once for all parts of the page. A failed question is asked again. */
  private readonly session = inject(HttpClient).get<Session>('/api/me').pipe(shareReplay(1));

  /** Refused with SIGNED_OUT (401) or NOT_REGISTERED (403) in the cloud. */
  me(): Observable<Session> {
    return this.session;
  }

  /**
   * For a component that only adapts to the person: undefined until the answer is there, null when there is none. The
   * backend decides what the person may do. Each component calls this while it is created, so that a failed question is
   * asked again by the next one.
   */
  current(): Signal<Session | null | undefined> {
    return toSignal(this.me().pipe(catchError(() => of(null))));
  }
}

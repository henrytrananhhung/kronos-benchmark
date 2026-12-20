import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, shareReplay } from 'rxjs';
import { Session } from '../../shared/models/session.model';

@Injectable({ providedIn: 'root' })
export class SessionService {
  /** Asked once for all parts of the page. A failed question is asked again. */
  private readonly session = inject(HttpClient).get<Session>('/api/me').pipe(shareReplay(1));

  /** Refused with SIGNED_OUT (401) or NOT_REGISTERED (403) in the cloud. */
  me(): Observable<Session> {
    return this.session;
  }
}

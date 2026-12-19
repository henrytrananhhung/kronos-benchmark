import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Session } from '../../shared/models/session.model';

@Injectable({ providedIn: 'root' })
export class SessionService {
  private readonly http = inject(HttpClient);

  /** Refused with SIGNED_OUT (401) or NOT_REGISTERED (403) in the cloud. */
  me(): Observable<Session> {
    return this.http.get<Session>('/api/me');
  }
}

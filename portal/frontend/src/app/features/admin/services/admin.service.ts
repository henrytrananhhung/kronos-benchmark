import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { AccessChange, AdminAccess, AuditLine, StopAnswer } from '../models/admin.model';

/** Only for administrators: participant access, the audit and Stop. The backend refuses everybody else. */
@Injectable({ providedIn: 'root' })
export class AdminService {
  private readonly http = inject(HttpClient);

  access(): Observable<AdminAccess> {
    return this.http.get<AdminAccess>('/api/admin/access');
  }

  /** Asks the monitor to change the IAP policy. The answer comes later, with {@link access}. */
  change(add: string[], remove: string[]): Observable<AccessChange> {
    return this.http.post<AccessChange>('/api/admin/access/changes', { add, remove });
  }

  audit(days: number, actor: string, action: string): Observable<AuditLine[]> {
    let params = new HttpParams().set('days', days);
    if (actor.trim()) {
      params = params.set('actor', actor.trim());
    }
    if (action.trim()) {
      params = params.set('action', action.trim());
    }
    return this.http.get<AuditLine[]>('/api/admin/audit', { params });
  }

  /** Asks the VM to stop Kronos and itself. It answers within seconds. */
  stop(): Observable<StopAnswer> {
    return this.http.post<StopAnswer>('/api/admin/stop', null);
  }

  /** The VM's last answer: a stop that has begun can still fail. */
  stopAnswer(): Observable<StopAnswer> {
    return this.http.get<StopAnswer>('/api/admin/stop');
  }
}

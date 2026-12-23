import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  Hosting,
  Infrastructure,
  MonitoredResource,
  MonitoringSettings,
  ResourceType,
} from '../../shared/models/monitoring.model';

/** The infrastructure monitoring: its settings for each application, and what it found for each run. */
@Injectable({ providedIn: 'root' })
export class MonitoringService {
  private readonly http = inject(HttpClient);

  settings(applicationId: string): Observable<MonitoringSettings> {
    return this.http.get<MonitoringSettings>(this.url(applicationId));
  }

  save(
    applicationId: string,
    projectId: string,
    resources: MonitoredResource[],
  ): Observable<MonitoringSettings> {
    return this.http.put<MonitoringSettings>(this.url(applicationId), { projectId, resources });
  }

  turnOff(applicationId: string): Observable<MonitoringSettings> {
    return this.http.delete<MonitoringSettings>(this.url(applicationId));
  }

  /** Only for administrators: lets Kronos read in this project, for all applications of the same owner. */
  approve(applicationId: string, projectId: string): Observable<MonitoringSettings> {
    return this.http.put<MonitoringSettings>(`${this.url(applicationId)}/approval`, { projectId });
  }

  withdraw(applicationId: string): Observable<MonitoringSettings> {
    return this.http.delete<MonitoringSettings>(`${this.url(applicationId)}/approval`);
  }

  /** Asks the monitor whether it can read every resource. The answer comes later, with the settings. */
  check(applicationId: string): Observable<MonitoringSettings> {
    return this.http.post<MonitoringSettings>(`${this.url(applicationId)}/check`, null);
  }

  /** Where the application runs, and what in its project does not serve it. */
  hosting(
    applicationId: string,
    where: Hosting,
    platform: string | null,
    notPart: MonitoredResource[],
  ): Observable<MonitoringSettings> {
    return this.http.put<MonitoringSettings>(`${this.url(applicationId)}/hosting`, {
      where,
      platform,
      notPart,
    });
  }

  /**
   * That the named resources serve all of the application's requests. Counts for the settings of now.
   *
   * @param notUsed kinds that the application does not use, for which Kronos could not look
   */
  confirm(applicationId: string, notUsed: ResourceType[] = []): Observable<MonitoringSettings> {
    return this.http.post<MonitoringSettings>(`${this.url(applicationId)}/confirmation`, {
      notUsed,
    });
  }

  /** Only for administrators: the application runs outside Google Cloud. */
  approveOutside(applicationId: string): Observable<MonitoringSettings> {
    return this.http.put<MonitoringSettings>(`${this.url(applicationId)}/outside-approval`, null);
  }

  withdrawOutside(applicationId: string): Observable<MonitoringSettings> {
    return this.http.delete<MonitoringSettings>(`${this.url(applicationId)}/outside-approval`);
  }

  infrastructure(runId: string): Observable<Infrastructure> {
    return this.http.get<Infrastructure>(this.runUrl(runId));
  }

  /** Reads the measurements of a finished run again. The run itself is not repeated. */
  collectAgain(runId: string): Observable<Infrastructure> {
    return this.http.post<Infrastructure>(this.runUrl(runId), null);
  }

  private url(applicationId: string): string {
    return `/api/applications/${encodeURIComponent(applicationId)}/monitoring`;
  }

  private runUrl(runId: string): string {
    return `/api/runs/${encodeURIComponent(runId)}/infrastructure`;
  }
}

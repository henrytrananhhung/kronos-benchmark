import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, shareReplay } from 'rxjs';
import {
  ApplicationSummary,
  DemoAvailability,
  DemoMode,
  ExampleConfiguration,
  IntegrationExample,
  SavedApplication,
} from '../../shared/models/application.model';

@Injectable({ providedIn: 'root' })
export class ApplicationsService {
  private readonly http = inject(HttpClient);
  /** A setting of the portal, so it is asked once. A failed question is asked again. */
  private readonly demos = this.http.get<DemoAvailability>('/api/demo').pipe(shareReplay(1));

  findAll(): Observable<ApplicationSummary[]> {
    return this.http.get<ApplicationSummary[]>('/api/applications');
  }

  find(id: string): Observable<SavedApplication> {
    return this.http.get<SavedApplication>(this.url(id));
  }

  save(id: string, configuration: string): Observable<SavedApplication> {
    return this.http.put<SavedApplication>(this.url(id), { configuration });
  }

  saveKey(id: string, key: string): Observable<void> {
    return this.http.put<void>(`${this.url(id)}/management-key`, { key });
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(this.url(id));
  }

  integrationExamples(): Observable<IntegrationExample[]> {
    return this.http.get<IntegrationExample[]>('/api/integration-examples');
  }

  examples(): Observable<ExampleConfiguration[]> {
    return this.http.get<ExampleConfiguration[]>('/api/examples');
  }

  /** Whether the portal can create the demos with their key. The key never reaches the browser. */
  demo(): Observable<DemoAvailability> {
    return this.demos;
  }

  /** Creates the demo application of a mode, or returns the one that exists. Starts nothing. */
  openDemo(mode: DemoMode): Observable<SavedApplication> {
    return this.http.post<SavedApplication>('/api/demo', null, { params: { mode } });
  }

  private url(id: string): string {
    return `/api/applications/${encodeURIComponent(id)}`;
  }
}

import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ApplicationSummary,
  DemoAvailability,
  ExampleConfiguration,
  IntegrationExample,
  SavedApplication,
} from '../../shared/models/application.model';

@Injectable({ providedIn: 'root' })
export class ApplicationsService {
  private readonly http = inject(HttpClient);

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

  /** Whether the portal can create the demo with the mock's key. The key never reaches the browser. */
  demo(): Observable<DemoAvailability> {
    return this.http.get<DemoAvailability>('/api/demo');
  }

  /** Creates the demo application, or returns the one that exists. Starts nothing. */
  openDemo(): Observable<SavedApplication> {
    return this.http.post<SavedApplication>('/api/demo', null);
  }

  private url(id: string): string {
    return `/api/applications/${encodeURIComponent(id)}`;
  }
}

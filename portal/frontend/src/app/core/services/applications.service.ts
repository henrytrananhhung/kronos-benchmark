import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ApplicationSummary,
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

  private url(id: string): string {
    return `/api/applications/${encodeURIComponent(id)}`;
  }
}

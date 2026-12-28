import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Observable, shareReplay } from 'rxjs';
import {
  ApplicationAccess,
  ApplicationSummary,
  DemoAvailability,
  DemoMode,
  ExampleConfiguration,
  GrantableRole,
  IntegrationExample,
  SavedApplication,
} from '~/shared/models/application.model';
import { rememberIn } from './latest';

@Injectable({ providedIn: 'root' })
export class ApplicationsService {
  private readonly http = inject(HttpClient);
  /** A setting of the portal, so it is asked once. A failed question is asked again. */
  private readonly demos = this.http.get<DemoAvailability>('/api/demo').pipe(shareReplay(1));

  /** The last answer of findAll. A page may show it at once, while it asks anew. */
  readonly latest = signal<ApplicationSummary[] | null>(null);

  findAll(): Observable<ApplicationSummary[]> {
    return this.http.get<ApplicationSummary[]>('/api/applications').pipe(rememberIn(this.latest));
  }

  find(id: string): Observable<SavedApplication> {
    return this.http.get<SavedApplication>(this.url(id));
  }

  /**
   * Saves a configuration. The backend refuses it when the saved one is no longer the one that was changed.
   *
   * @param basedOn the revision that was changed, or null for a new application, which never replaces another one
   */
  save(id: string, configuration: string, basedOn: string | null): Observable<SavedApplication> {
    const headers: Record<string, string> =
      basedOn === null ? { 'If-None-Match': '*' } : { 'If-Match': `"${basedOn}"` };
    return this.http.put<SavedApplication>(this.url(id), { configuration }, { headers });
  }

  /** Only for administrators: allows load to this destination, for all applications of the same owner. */
  approveTarget(id: string, origin: string): Observable<SavedApplication> {
    return this.http.put<SavedApplication>(`${this.url(id)}/target-approval`, { origin });
  }

  /** Only for administrators: refuses new benchmarks at the destination of this application. */
  revokeTarget(id: string): Observable<SavedApplication> {
    return this.http.delete<SavedApplication>(`${this.url(id)}/target-approval`);
  }

  /** For the owner and administrators: who else has which role on the application and all its runs. */
  access(id: string): Observable<ApplicationAccess> {
    return this.http.get<ApplicationAccess>(`${this.url(id)}/access`);
  }

  /** Gives one or several registered participants a role. When one cannot get it, nobody does. */
  grantAccess(id: string, emails: string[], role: GrantableRole): Observable<ApplicationAccess> {
    return this.http.post<ApplicationAccess>(`${this.url(id)}/access`, { emails, role });
  }

  /** Gives one person another role. */
  changeRole(id: string, email: string, role: GrantableRole): Observable<ApplicationAccess> {
    return this.http.put<ApplicationAccess>(`${this.url(id)}/access/${encodeURIComponent(email)}`, {
      role,
    });
  }

  /**
   * Ends the person's access to the application and all its reports, and excludes the person while it is shared with
   * all participants. Runs the person started go on, and stay theirs to follow, stop and clean up.
   */
  revokeAccess(id: string, email: string): Observable<ApplicationAccess> {
    return this.http.delete<ApplicationAccess>(
      `${this.url(id)}/access/${encodeURIComponent(email)}`,
    );
  }

  /** Every registered participant, now and later, gets this role unless excluded. */
  shareWithEveryone(id: string, role: GrantableRole): Observable<ApplicationAccess> {
    return this.http.put<ApplicationAccess>(`${this.url(id)}/access-all`, { role });
  }

  /** Ends the sharing with all. Roles of their own and exclusions stay. */
  unshareWithEveryone(id: string): Observable<ApplicationAccess> {
    return this.http.delete<ApplicationAccess>(`${this.url(id)}/access-all`);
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

import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import {
  PendingCleanup,
  Preset,
  RunCases,
  RunProgress,
  RunSummary,
  StartReadiness,
  StartRun,
  Visibility,
  WorkerStatus,
} from '~/shared/models/run.model';
import { rememberIn } from './latest';

@Injectable({ providedIn: 'root' })
export class RunsService {
  private readonly http = inject(HttpClient);

  /** The last answers of findAll and worker. A page may show them at once, while it asks anew. */
  readonly latest = signal<RunSummary[] | null>(null);
  readonly latestWorker = signal<WorkerStatus | null>(null);

  worker(): Observable<WorkerStatus> {
    return this.http.get<WorkerStatus>('/api/worker').pipe(rememberIn(this.latestWorker));
  }

  findAll(): Observable<RunSummary[]> {
    return this.http.get<RunSummary[]>('/api/runs').pipe(rememberIn(this.latest));
  }

  find(runId: string): Observable<RunProgress> {
    return this.http.get<RunProgress>(this.url(runId));
  }

  start(run: StartRun): Observable<RunProgress> {
    return this.http.post<RunProgress>('/api/runs', run);
  }

  /** Everything that Kronos looks at before a start: what stops it, and what is only worth knowing. */
  readiness(applicationId: string, preset: Preset): Observable<StartReadiness> {
    return this.http.get<StartReadiness>('/api/runs/readiness', {
      params: { applicationId, preset },
    });
  }

  /**
   * Has the access to Google Cloud checked again, when the backend finds that needed, and gives the same answer as
   * {@link readiness}. The check itself takes some seconds.
   */
  checkAgain(applicationId: string, preset: Preset): Observable<StartReadiness> {
    return this.http.post<StartReadiness>('/api/runs/readiness', null, {
      params: { applicationId, preset },
    });
  }

  /** The response cases the run tested, and whether the saved setup has changed since. */
  cases(runId: string): Observable<RunCases> {
    return this.http.get<RunCases>(`${this.url(runId)}/cases`);
  }

  /** Test data of earlier runs that stands in the way of a run of this application. */
  inTheWay(applicationId: string): Observable<PendingCleanup[]> {
    return this.http.get<PendingCleanup[]>('/api/runs/in-the-way', { params: { applicationId } });
  }

  /** Asks the worker to remove the test data the run has kept, or to try again. */
  cleanUp(runId: string): Observable<RunProgress> {
    return this.http
      .post<RunProgress>(`${this.url(runId)}/cleanup`, null)
      .pipe(tap(() => this.forget()));
  }

  cancel(runId: string): Observable<RunProgress> {
    return this.http.post<RunProgress>(`${this.url(runId)}/cancel`, null);
  }

  /** Shares the report with everybody who may use this Kronos, or makes it private again. */
  setVisibility(runId: string, visibility: Visibility): Observable<RunProgress> {
    return this.http
      .put<RunProgress>(`${this.url(runId)}/visibility`, { visibility })
      .pipe(tap(() => this.forget()));
  }

  /** Only for administrators: deletes the report and the evidence of this run. */
  delete(runId: string): Observable<void> {
    return this.http.delete<void>(this.url(runId)).pipe(tap(() => this.forget()));
  }

  /** What is remembered would show the opposite of what the person has just done. */
  private forget(): void {
    this.latest.set(null);
    this.latestWorker.set(null);
  }

  /** Address of result.json, the file of the worker. */
  resultUrl(runId: string): string {
    return `${this.url(runId)}/result`;
  }

  /** Address of a ZIP file with all evidence. */
  evidenceUrl(runId: string): string {
    return `${this.url(runId)}/evidence`;
  }

  private url(runId: string): string {
    return `/api/runs/${encodeURIComponent(runId)}`;
  }
}

import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  PendingCleanup,
  RunCases,
  RunProgress,
  RunSummary,
  StartRun,
  Visibility,
  WorkerStatus,
} from '../../shared/models/run.model';

@Injectable({ providedIn: 'root' })
export class RunsService {
  private readonly http = inject(HttpClient);

  worker(): Observable<WorkerStatus> {
    return this.http.get<WorkerStatus>('/api/worker');
  }

  findAll(): Observable<RunSummary[]> {
    return this.http.get<RunSummary[]>('/api/runs');
  }

  find(runId: string): Observable<RunProgress> {
    return this.http.get<RunProgress>(this.url(runId));
  }

  start(run: StartRun): Observable<RunProgress> {
    return this.http.post<RunProgress>('/api/runs', run);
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
    return this.http.post<RunProgress>(`${this.url(runId)}/cleanup`, null);
  }

  cancel(runId: string): Observable<RunProgress> {
    return this.http.post<RunProgress>(`${this.url(runId)}/cancel`, null);
  }

  /** Shares the report with everybody who may use this Kronos, or makes it private again. */
  setVisibility(runId: string, visibility: Visibility): Observable<RunProgress> {
    return this.http.put<RunProgress>(`${this.url(runId)}/visibility`, { visibility });
  }

  /** Only for administrators: deletes the report and the evidence of this run. */
  delete(runId: string): Observable<void> {
    return this.http.delete<void>(this.url(runId));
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

import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Preset, RunOptions } from '../../shared/models/run.model';
import { WorkloadPreview, WorkloadSettings } from '../../shared/models/workload.model';

/** The workloads as Java plans them. Nothing here is calculated in the browser. */
@Injectable({ providedIn: 'root' })
export class WorkloadsService {
  private readonly http = inject(HttpClient);

  settings(): Observable<WorkloadSettings> {
    return this.http.get<WorkloadSettings>('/api/workloads');
  }

  /** Plans only; sends nothing to any application. Refuses wrong options with INVALID_OPTIONS. */
  preview(preset: Preset, options: RunOptions): Observable<WorkloadPreview> {
    return this.http.post<WorkloadPreview>('/api/workloads/preview', { preset, options });
  }
}

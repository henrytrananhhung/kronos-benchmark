import { HttpClient } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, Observable, of, shareReplay } from 'rxjs';
import { Preset, RunOptions } from '~/shared/models/run.model';
import { WorkloadPreview, WorkloadSettings } from '~/shared/models/workload.model';

/** The workloads as Java plans them. Nothing here is calculated in the browser. */
@Injectable({ providedIn: 'root' })
export class WorkloadsService {
  private readonly http = inject(HttpClient);
  /** Fixed numbers of this release, so they are asked once. A failed question is asked again. */
  private readonly fixed = this.http.get<WorkloadSettings>('/api/workloads').pipe(shareReplay(1));

  settings(): Observable<WorkloadSettings> {
    return this.fixed;
  }

  /** For a component that only shows them: undefined until the answer is there, null when there is none. */
  current(): Signal<WorkloadSettings | null | undefined> {
    return toSignal(this.settings().pipe(catchError(() => of(null))));
  }

  /** Plans only; sends nothing to any application. Refuses wrong options with INVALID_OPTIONS. */
  preview(preset: Preset, options: RunOptions): Observable<WorkloadPreview> {
    return this.http.post<WorkloadPreview>('/api/workloads/preview', { preset, options });
  }
}

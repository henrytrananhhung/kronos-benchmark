import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { RunsService } from '../../../core/services/runs.service';
import { RunResult } from '../models/result.model';

@Injectable({ providedIn: 'root' })
export class ResultsService {
  private readonly http = inject(HttpClient);
  private readonly runs = inject(RunsService);

  find(runId: string): Observable<RunResult> {
    return this.http.get<RunResult>(this.runs.resultUrl(runId));
  }
}

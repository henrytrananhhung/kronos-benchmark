import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ConfigurationPreview } from '../models/preview.model';

/** Findings and requests come from the Java code that the benchmark uses. The browser never builds requests. */
@Injectable({ providedIn: 'root' })
export class PreviewsService {
  private readonly http = inject(HttpClient);

  create(configuration: string, sampleSeedResponse: string): Observable<ConfigurationPreview> {
    return this.http.post<ConfigurationPreview>('/api/previews', {
      configuration,
      sampleSeedResponse,
    });
  }
}

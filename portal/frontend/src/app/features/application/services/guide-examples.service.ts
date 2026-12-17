import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of, shareReplay, switchMap } from 'rxjs';
import { ApplicationsService } from '../../../core/services/applications.service';
import { ConfigurationPreview } from '../models/preview.model';
import { getAt, JsonValue } from '../utils/json-document';
import { PreviewsService } from './previews.service';

/** A published example configuration with a Seed response and the requests that Java builds from both. */
export interface WorkedExample {
  configuration: JsonValue;
  configurationText: string;
  seedResponse: string;
  preview: ConfigurationPreview;
}

/** The examples of the Integration Guide. The requests come from the code of the benchmark, so they are never invented. */
@Injectable({ providedIn: 'root' })
export class GuideExamples {
  private readonly previews = inject(PreviewsService);
  private readonly examples = inject(ApplicationsService).examples().pipe(shareReplay(1));

  /** The example, or null when the portal cannot be reached. */
  find(id: string): Observable<WorkedExample | null> {
    return this.examples.pipe(
      map((examples) => examples.find((example) => example.id === id)!),
      switchMap(({ configuration, seedResponse }) =>
        this.previews.create(configuration, seedResponse).pipe(
          map((preview) => ({
            configuration: JSON.parse(configuration) as JsonValue,
            configurationText: configuration,
            seedResponse,
            preview,
          })),
        ),
      ),
      catchError(() => of(null)),
    );
  }
}

/** One part of the configuration as it stands in the file, such as the description of one API. */
export function partOf(example: WorkedExample | null | undefined, ...path: string[]): string {
  const part = getAt(example?.configuration, path);
  return part === undefined ? '' : JSON.stringify({ [path.at(-1)!]: part }, null, 2);
}

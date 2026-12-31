import { Injectable, signal } from '@angular/core';
import { NO_FILTERS, RunFilters } from '../utils/run-filters';

/**
 * The filters of Reports. They outlive the page, so that somebody who opens another page and comes back finds the same
 * list. The page also shows them in its address, which a reload of the browser and a bookmark keep.
 */
@Injectable({ providedIn: 'root' })
export class ReportFilters {
  readonly current = signal<RunFilters>(NO_FILTERS);
}

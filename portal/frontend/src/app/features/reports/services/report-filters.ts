import { effect, Injectable, signal } from '@angular/core';
import { NO_FILTERS, RunFilters } from '../utils/run-filters';

const OWNER = 'kronos.reports.owner';

/**
 * The filters of Reports. They outlive the page, so that somebody who opens another page and comes back finds the same
 * list. The page also shows them in its address, which a reload of the browser and a bookmark keep. Only the owner never
 * stands there, because it is an email address: this tab of the browser keeps it for a reload.
 */
@Injectable({ providedIn: 'root' })
export class ReportFilters {
  readonly current = signal<RunFilters>({
    ...NO_FILTERS,
    owner: sessionStorage.getItem(OWNER) ?? '',
  });

  constructor() {
    effect(() => sessionStorage.setItem(OWNER, this.current().owner));
  }
}

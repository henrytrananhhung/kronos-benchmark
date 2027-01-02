import { effect, Injectable, signal, untracked } from '@angular/core';
import { NO_FILTERS, RunFilters } from '../utils/run-filters';

const ACCOUNT = 'kronos.reports.account';
const OWNER = 'kronos.reports.owner';

/**
 * The filters of Reports. They outlive the page, so that somebody who opens another page and comes back finds the same
 * list. The page also shows them in its address, which a reload of the browser and a bookmark keep. Only the owner never
 * stands there, because it is an email address: this tab of the browser keeps it for a reload, and only for the person
 * who chose it. Somebody else can sign in to the same browser, in this tab or in another one.
 */
@Injectable({ providedIn: 'root' })
export class ReportFilters {
  readonly current = signal<RunFilters>(NO_FILTERS);
  /** Who is signed in. Nothing is kept until that is known. */
  private readonly account = signal<string | null>(null);

  constructor() {
    effect(() => {
      const account = this.account();
      const { owner } = this.current();
      if (account !== null) {
        sessionStorage.setItem(ACCOUNT, account);
        sessionStorage.setItem(OWNER, owner);
      }
    });
  }

  /**
   * Call it with every answer about who is signed in. It brings back the owner that this person chose before a reload, and
   * forgets the choice of anybody else, also while the page is open.
   */
  signedInAs(account: string): void {
    if (untracked(this.account) === account) {
      return;
    }
    const own = sessionStorage.getItem(ACCOUNT) === account;
    const owner = (own && sessionStorage.getItem(OWNER)) || NO_FILTERS.owner;
    this.current.update((current) => ({ ...current, owner }));
    this.account.set(account);
  }
}

import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin, tap } from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';
import { showRemembered } from '~/core/services/latest';
import { RunsService } from '~/core/services/runs.service';
import { SessionService } from '~/core/services/session.service';
import { AppIdentityComponent } from '~/shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '~/shared/components/pending-cleanup/pending-cleanup.component';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { PendingCleanup, RunSummary, WorkerStatus } from '~/shared/models/run.model';
import { poll } from '~/shared/utils/polling';
import { ReportFiltersComponent } from '../components/report-filters/report-filters.component';
import { ReportFilters } from '../services/report-filters';
import {
  filterRuns,
  filtersOf,
  isFiltered,
  lastMinute,
  queryOf,
  rangeOf,
} from '../utils/run-filters';

const POLL_MILLIS = 5_000;
/** How many runs the table shows at first, and with each click more. Drawing all of them takes long when there are many. */
const RUNS_AT_ONCE = 50;

function pendingByRun(worker: WorkerStatus | null): Map<string, PendingCleanup> {
  return new Map(worker?.pendingCleanups.map((entry) => [entry.runId, entry]));
}

/** Reports: every run with its result, the newest first. Opened again, it shows what it knew until the new answer. */
@Component({
  selector: 'kronos-reports-page',
  imports: [
    AppIdentityComponent,
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
    MessageComponent,
    PendingCleanupComponent,
    ReportFiltersComponent,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './reports-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportsPageComponent {
  private readonly service = inject(RunsService);

  protected readonly runs = signal<RunSummary[] | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  private readonly reportFilters = inject(ReportFilters);
  protected readonly filters = this.reportFilters.current;
  /** Test data that runs still keep, by run ID. */
  protected readonly pending = signal(pendingByRun(this.service.latestWorker()));

  private readonly sessions = inject(SessionService);
  private readonly session = this.sessions.current();
  /** Whether several people use this Kronos. Only then owners and visibility matter. */
  protected readonly severalPeople = computed(() => this.session()?.mode === 'IAP');

  /** The time that "Today" counts from. New with every answer, so that a page left open goes on after midnight. */
  private readonly now = signal(new Date());
  protected readonly period = computed(() => rangeOf(this.filters(), this.now()));
  /** The first and the last minute of the chosen period. Null when there is no limit. */
  protected readonly range = computed(() => {
    const period = this.period();
    return period.from || period.before ? { from: period.from, to: lastMinute(period) } : null;
  });
  protected readonly backwards = computed(() => {
    const { from, before } = this.period();
    return !!from && !!before && from >= before;
  });
  protected readonly timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  /** Every run that fits the filters, also those that the table does not show yet. */
  protected readonly matching = computed(() =>
    filterRuns(this.runs() ?? [], this.filters(), this.period()),
  );
  /** Other filters start with their newest runs again. */
  private readonly limit = linkedSignal({ source: this.filters, computation: () => RUNS_AT_ONCE });
  protected readonly shown = computed(() => this.matching().slice(0, this.limit()));

  /**
   * Asked again every few seconds, so that states of runs and of their test data stay current. Who is signed in is asked with
   * them: the list is that of the new person as soon as somebody signs in with another account, also in another tab.
   */
  constructor() {
    this.keepInAddress();
    const remembered = this.service.latest();
    showRemembered(this.service.latest, this.runs);
    poll(POLL_MILLIS, () =>
      forkJoin({
        session: this.sessions.ask(),
        runs: this.service.findAll(),
        worker: this.service.worker(),
      }).pipe(
        tap({
          error: (error: unknown) => {
            this.error.set(toApiError(error));
            // Runs that this visit has read stay. What it only remembers may not be readable any more.
            if (this.runs() === remembered) {
              this.runs.set(null);
            }
          },
        }),
      ),
    )
      .pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(({ session, runs, worker }) => {
        this.error.set(null);
        this.reportFilters.signedInAs(session.email);
        this.now.set(new Date());
        this.runs.set(runs);
        this.pending.set(pendingByRun(worker));
      });
  }

  /**
   * Filters in the address count first, then those of the last visit. After that the address follows the filters. The
   * owner never stands in it, so the one that was chosen stays.
   */
  private keepInAddress(): void {
    const route = inject(ActivatedRoute);
    const router = inject(Router);
    const asked = filtersOf(route.snapshot.queryParamMap);
    if (isFiltered(asked)) {
      this.filters.set({ ...asked, owner: this.filters().owner });
    }
    const query = toSignal(route.queryParamMap);
    effect(() => {
      // Also when the address loses them, for example by a click on the tab Reports.
      query();
      const address = router.createUrlTree([], {
        relativeTo: route,
        queryParams: queryOf(this.filters()),
      });
      if (router.serializeUrl(address) !== router.url) {
        void router.navigateByUrl(address, { replaceUrl: true, scroll: 'manual' });
      }
    });
  }

  protected showMore(): void {
    this.limit.update((limit) => limit + RUNS_AT_ONCE);
  }

  /** Shows the requested cleanup at once, without waiting for the next question. */
  protected cleanupRequested(runId: string, pending: PendingCleanup | null): void {
    const next = new Map(this.pending());
    if (pending) {
      next.set(runId, pending);
    } else {
      next.delete(runId);
    }
    this.pending.set(next);
  }
}

import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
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

const POLL_MILLIS = 5_000;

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
    MatFormFieldModule,
    MatSelectModule,
    MessageComponent,
    PendingCleanupComponent,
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
  protected readonly filter = signal('');
  /** Test data that runs still keep, by run ID. */
  protected readonly pending = signal(pendingByRun(this.service.latestWorker()));

  private readonly session = inject(SessionService).current();
  /** Whether several people use this Kronos. Only then owners and visibility matter. */
  protected readonly severalPeople = computed(() => this.session()?.mode === 'IAP');

  protected readonly applications = computed(() => {
    const names = new Map<string, string>();
    for (const run of this.runs() ?? []) {
      if (run.applicationId && !names.has(run.applicationId)) {
        names.set(run.applicationId, run.applicationName ?? run.applicationId);
      }
    }
    return [...names].map(([id, name]) => ({ id, name }));
  });
  protected readonly shown = computed(() =>
    (this.runs() ?? []).filter((run) => !this.filter() || run.applicationId === this.filter()),
  );

  /** Asked again every few seconds, so that states of runs and of their test data stay current. */
  constructor() {
    const remembered = this.service.latest();
    showRemembered(this.service.latest, this.runs);
    poll(POLL_MILLIS, () =>
      forkJoin({ runs: this.service.findAll(), worker: this.service.worker() }).pipe(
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
      .subscribe(({ runs, worker }) => {
        this.error.set(null);
        this.runs.set(runs);
        this.pending.set(pendingByRun(worker));
      });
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

import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, exhaustMap, forkJoin, map, of, timer } from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { RunsService } from '../../../core/services/runs.service';
import { SessionService } from '../../../core/services/session.service';
import { AppIdentityComponent } from '../../../shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '../../../shared/components/pending-cleanup/pending-cleanup.component';
import { GuideLinkComponent } from '../../../shared/components/guide-link/guide-link.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { PendingCleanup, RunSummary } from '../../../shared/models/run.model';

const POLL_MILLIS = 5_000;

/** Reports: every run with its result, the newest first. */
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
  protected readonly runs = signal<RunSummary[] | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly filter = signal('');
  /** Test data that runs still keep, by run ID. */
  protected readonly pending = signal(new Map<string, PendingCleanup>());

  /** Whether several people use this Kronos. Only then owners and visibility matter. */
  protected readonly severalPeople = toSignal(
    inject(SessionService)
      .me()
      .pipe(
        map(({ mode }) => mode === 'IAP'),
        catchError(() => of(false)),
      ),
    { initialValue: false },
  );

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

  private readonly service = inject(RunsService);

  /** Asked again every few seconds, so that states of runs and of their test data stay current. */
  constructor() {
    timer(0, POLL_MILLIS)
      .pipe(
        exhaustMap(() =>
          forkJoin({ runs: this.service.findAll(), worker: this.service.worker() }).pipe(
            catchError((error: unknown) => {
              this.error.set(toApiError(error));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe(({ runs, worker }) => {
        this.error.set(null);
        this.runs.set(runs);
        this.pending.set(new Map(worker.pendingCleanups.map((entry) => [entry.runId, entry])));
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

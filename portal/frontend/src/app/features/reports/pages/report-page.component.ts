import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import {
  catchError,
  EMPTY,
  exhaustMap,
  of,
  startWith,
  Subject,
  switchMap,
  takeWhile,
  timer,
} from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { RunsService } from '../../../core/services/runs.service';
import { AppIdentityComponent } from '../../../shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '../../../shared/components/pending-cleanup/pending-cleanup.component';
import { GuideLinkComponent } from '../../../shared/components/guide-link/guide-link.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { MIX_INITIALS } from '../../../shared/models/operations';
import { RunProgress, Verdict } from '../../../shared/models/run.model';
import { MixPipe } from '../../../shared/pipes/mix.pipe';
import { ChecksTableComponent } from '../components/checks-table/checks-table.component';
import { ExecutionReportComponent } from '../components/execution-report/execution-report.component';
import { ReportAccessComponent } from '../components/report-access/report-access.component';
import { ExecutionResult, RunResult } from '../../../shared/models/result.model';
import { ResultsService } from '../../../core/services/results.service';

const MEANINGS: Record<Verdict, string> = {
  PASS: 'No rule was broken, and all evidence is there.',
  FAIL: 'At least one rule was broken, and there is proof for it.',
  INCOMPLETE: 'No broken rule was proven, but evidence is missing. This is not a pass.',
  INVALID: 'Kronos did not send the agreed load, so the result says nothing about the application.',
};

/** The result of one run, made for reading on the screen and on paper. */
@Component({
  selector: 'kronos-report-page',
  imports: [
    AppIdentityComponent,
    ChecksTableComponent,
    DatePipe,
    DecimalPipe,
    ExecutionReportComponent,
    GuideLinkComponent,
    MatButtonModule,
    MessageComponent,
    MixPipe,
    PendingCleanupComponent,
    ReportAccessComponent,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './report-page.component.html',
  styleUrl: './report-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportPageComponent {
  private readonly results = inject(ResultsService);
  private readonly router = inject(Router);
  protected readonly runs = inject(RunsService);
  protected readonly initials = MIX_INITIALS;

  /** From the address. */
  readonly runId = input.required<string>();

  protected readonly result = signal<RunResult | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  /** The state of the run, for its test data. Apart from the result. */
  protected readonly progress = signal<RunProgress | null>(null);
  private readonly followAgain = new Subject<void>();
  protected readonly meaning = computed(() => {
    const result = this.result();
    return result ? (MEANINGS[result.verdict] ?? '') : '';
  });

  constructor() {
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.results.find(runId).pipe(
            catchError((error: unknown) => {
              this.error.set(toApiError(error));
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((result) => this.result.set(result));
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.followAgain.pipe(
            startWith(undefined),
            switchMap(() =>
              timer(0, 2_000).pipe(
                exhaustMap(() => this.runs.find(runId).pipe(catchError(() => EMPTY))),
                takeWhile((progress) => progress.pendingCleanup?.state === 'CLEANING', true),
              ),
            ),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((progress) => this.progress.set(progress));
  }

  /** The worker was asked to clean up: follow it until it is done. */
  protected cleanupRequested(progress: RunProgress): void {
    this.progress.set(progress);
    this.followAgain.next();
  }

  protected leave(): void {
    void this.router.navigate(['/reports']);
  }

  protected brokenRules(execution: ExecutionResult): number {
    return execution.checks.filter((check) => check.status === 'FAIL').length;
  }

  protected print(): void {
    window.print();
  }
}

import { DatePipe, DecimalPipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  input,
  signal,
} from '@angular/core';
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
import { MonitoringService } from '../../../core/services/monitoring.service';
import { RunsService } from '../../../core/services/runs.service';
import { AppIdentityComponent } from '../../../shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '../../../shared/components/pending-cleanup/pending-cleanup.component';
import { GuideLinkComponent } from '../../../shared/components/guide-link/guide-link.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { Infrastructure } from '../../../shared/models/monitoring.model';
import { MIX_INITIALS } from '../../../shared/models/operations';
import { RunProgress, Verdict } from '../../../shared/models/run.model';
import { MixPipe } from '../../../shared/pipes/mix.pipe';
import { ChecksTableComponent } from '../components/checks-table/checks-table.component';
import { ExecutionReportComponent } from '../components/execution-report/execution-report.component';
import { ReportAccessComponent } from '../components/report-access/report-access.component';
import { ExecutionResult, RunResult } from '../../../shared/models/result.model';
import { ResultsService } from '../../../core/services/results.service';
import { errorCount, runErrors } from '../../../shared/utils/outcomes';

/** Google publishes its measurements some minutes after the load, so asking more often finds nothing. */
const INFRASTRUCTURE_MILLIS = 30_000;

const MEANINGS: Record<Verdict, string> = {
  PASS: 'No business rule was broken, and all evidence of what was stored is there.',
  FAIL: 'The application broke at least one business rule, and there is proof for it.',
  INCOMPLETE:
    'Evidence is missing, so Kronos cannot judge. No broken rule was proven: this is neither a pass nor a proven failure of the application.',
  INVALID:
    'Kronos did not deliver the agreed load. That is a failure of the measurement, not of the application, so the result says nothing about it.',
};

/** The result of one run, made for reading on the screen and on paper. */
@Component({
  selector: 'kronos-report-page',
  // Printing shows the details too; on the screen they stay closed until somebody opens them.
  host: { '(window:beforeprint)': 'openDetails()' },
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
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly runs = inject(RunsService);
  protected readonly initials = MIX_INITIALS;

  /** From the address. */
  readonly runId = input.required<string>();

  protected readonly result = signal<RunResult | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  /** The state of the run, for its test data. Apart from the result. */
  protected readonly progress = signal<RunProgress | null>(null);
  private readonly followAgain = new Subject<void>();
  private readonly monitoring = inject(MonitoringService);
  /** Evidence about the infrastructure. It arrives after the result and never changes it. */
  protected readonly infrastructure = signal<Infrastructure | null>(null);
  protected readonly infrastructureProblem = signal<ApiError | null>(null);
  private readonly readInfrastructure = new Subject<void>();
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
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.readInfrastructure.pipe(
            startWith(undefined),
            switchMap(() =>
              timer(0, INFRASTRUCTURE_MILLIS).pipe(
                exhaustMap(() =>
                  this.monitoring.infrastructure(runId).pipe(
                    catchError((error: unknown) => {
                      this.infrastructureProblem.set(toApiError(error));
                      return EMPTY;
                    }),
                  ),
                ),
                takeWhile(({ pending }) => pending, true),
              ),
            ),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((infrastructure) => {
        this.infrastructureProblem.set(null);
        this.infrastructure.set(infrastructure);
      });
  }

  /** Asks for the measurements of this run once more, and follows them until they are there. */
  protected collectAgain(): void {
    this.monitoring.collectAgain(this.runId()).subscribe({
      next: (infrastructure) => {
        this.infrastructure.set(infrastructure);
        this.readInfrastructure.next();
      },
      error: (error: unknown) => this.infrastructureProblem.set(toApiError(error)),
    });
  }

  /** The worker was asked to clean up: follow it until it is done. */
  protected cleanupRequested(progress: RunProgress): void {
    this.progress.set(progress);
    this.followAgain.next();
  }

  protected leave(): void {
    void this.router.navigate(['/reports']);
  }

  /** Errors and missing answers of all workloads, as counted by the worker. Null without any. */
  protected readonly errors = computed(() => {
    const result = this.result();
    if (!result) {
      return null;
    }
    const errors = runErrors(result);
    const sent = result.executions.reduce(
      (sum, execution) => sum + (execution.metrics?.submitted ?? 0),
      0,
    );
    return errors > 0 && sent > 0 ? { errors, sent, rate: (errors / sent) * 100 } : null;
  });
  protected readonly errorCount = errorCount;

  protected openDetails(): void {
    this.host.nativeElement
      .querySelectorAll<HTMLDetailsElement>('details.report-details')
      .forEach((details) => (details.open = true));
  }

  protected brokenRules(execution: ExecutionResult): number {
    return execution.checks.filter((check) => check.status === 'FAIL').length;
  }

  protected print(): void {
    this.openDetails();
    window.print();
  }
}

import { DatePipe } from '@angular/common';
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
import { catchError, of, startWith, Subject, switchMap, takeWhile, tap } from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';
import { MonitoringService } from '~/core/services/monitoring.service';
import { RunsService } from '~/core/services/runs.service';
import { AppIdentityComponent } from '~/shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '~/shared/components/pending-cleanup/pending-cleanup.component';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { Infrastructure } from '~/shared/models/monitoring.model';
import { MIX_INITIALS } from '~/shared/models/operations';
import { RunProgress, Verdict } from '~/shared/models/run.model';
import { MixPipe } from '~/shared/pipes/mix.pipe';
import { ExecutionResult, RunResult } from '~/shared/models/result.model';
import { ResultsService } from '~/core/services/results.service';
import { errorCount } from '~/shared/utils/outcomes';
import { poll } from '~/shared/utils/polling';
import { ChecksTableComponent } from '../components/checks-table/checks-table.component';
import { ExecutionReportComponent } from '../components/execution-report/execution-report.component';
import { OfficialRecordComponent } from '../components/official-record/official-record.component';
import { ReportAccessComponent } from '../components/report-access/report-access.component';
import { MeasuredPipe } from '../pipes/measured.pipe';
import { SignsInWordsPipe } from '../pipes/signs-in-words.pipe';
import { deliveryShare } from '../utils/delivery-share';
import { findingsOf } from '../utils/requirement-groups';

/** The check of the delivery of the load, written by the worker. */
const DELIVERY_CHECK = 'performance.load-delivered';

/** Google publishes its measurements some minutes after the load, so asking more often finds nothing. */
const INFRASTRUCTURE_MILLIS = 30_000;

const MEANINGS: Record<Verdict, string> = {
  PASS: 'The evaluated business requirements are satisfied: no business rule was broken, and all evidence of what was stored is there.',
  FAIL: 'The evidence confirms that the application broke at least one agreed business rule.',
  INCOMPLETE:
    'Evidence is missing, so Kronos cannot judge. No broken rule was proven: this is neither a pass nor a proven failure of the application.',
  INVALID:
    'A limitation of the workload or of the measurement must be investigated before the numbers say anything about the application. It is not a failure of the application, and the cause is not yet known.',
};

/** The parts of each workload, in the order of the page. */
const SECTIONS = [
  { id: 'correctness', label: 'Functional correctness' },
  { id: 'performance', label: 'Non-functional evaluation' },
  { id: 'evidence', label: 'Evidence and execution' },
  { id: 'infrastructure', label: 'Google Cloud' },
  { id: 'generator', label: 'Load generator' },
  { id: 'details', label: 'Detailed verification' },
];

/** The result of one run, made for reading on the screen and on paper. */
@Component({
  selector: 'kronos-report-page',
  // Printing shows the details too; on the screen they stay closed until somebody opens them.
  host: { '(window:beforeprint)': 'openDetails()' },
  imports: [
    AppIdentityComponent,
    ChecksTableComponent,
    DatePipe,
    ExecutionReportComponent,
    OfficialRecordComponent,
    GuideLinkComponent,
    MatButtonModule,
    MeasuredPipe,
    MessageComponent,
    PendingCleanupComponent,
    ReportAccessComponent,
    RouterLink,
    SignsInWordsPipe,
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
  protected readonly sections = SECTIONS;
  private readonly mixPipe = new MixPipe();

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
              poll(2_000, () => this.runs.find(runId)).pipe(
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
              poll(INFRASTRUCTURE_MILLIS, () =>
                this.monitoring.infrastructure(runId).pipe(
                  tap({
                    error: (error: unknown) => this.infrastructureProblem.set(toApiError(error)),
                  }),
                ),
              ).pipe(takeWhile(({ pending }) => pending, true)),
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

  /** One row for each workload with what a reader needs first. Only numbers of result.json, nothing judged here. */
  protected readonly findings = computed(() =>
    (this.result()?.executions ?? []).map((execution) => this.finding(execution)),
  );
  /** Everything that failed or could not be judged, before anything else, with a way to its row. */
  protected readonly failures = computed(() => {
    const findings = findingsOf(this.result()?.executions ?? []);
    if (findings.length === 0) {
      return null;
    }
    const failed = findings.some(({ status }) => status === 'FAIL');
    const open = findings.some(({ status }) => status !== 'FAIL');
    return {
      findings,
      heading: !failed
        ? 'What could not be judged'
        : open
          ? 'What failed or could not be judged'
          : 'What failed',
    };
  });
  /**
   * Executions whose shortfall the worker reported without changing the verdict. Shown beside the result, so that a
   * passed business correctness is never read as the full official workload.
   */
  protected readonly shortfalls = computed(() => this.findings().filter((row) => row.shortfall));

  /** Goes to a part of the report without changing the address, so that the router is not involved. */
  protected jump(id: string): void {
    const target = this.host.nativeElement.querySelector<HTMLElement>(`[id="${id}"]`);
    if (target instanceof HTMLDetailsElement) {
      target.open = true;
    }
    target?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  protected openDetails(): void {
    this.host.nativeElement
      .querySelectorAll<HTMLDetailsElement>('details.report-details')
      .forEach((details) => (details.open = true));
  }

  private finding(execution: ExecutionResult) {
    const metrics = execution.metrics;
    const race = execution.workload.type === 'RACE';
    const series = metrics?.series ?? [];
    const answered = series.reduce((sum, second) => sum + second.completed, 0);
    const errors = metrics ? errorCount(metrics.total) : null;
    return {
      id: execution.workload.id,
      verdict: execution.verdict,
      correctness: execution.correctness ?? null,
      race,
      scheduled: metrics?.scheduled ?? null,
      sent: metrics?.submitted ?? null,
      dropped: metrics?.dropped ?? null,
      delivery: metrics ? deliveryShare(metrics.submitted, metrics.scheduled) : null,
      shortfall: execution.checks.some(
        (check) => check.id === DELIVERY_CHECK && check.status === 'REPORTED',
      ),
      throughput: !race && series.length > 0 ? answered / series.length : null,
      target: execution.workload.ratePerSecond ?? null,
      errors,
      errorRate:
        metrics && errors !== null && metrics.submitted > 0
          ? (errors / metrics.submitted) * 100
          : null,
      p95: metrics?.total?.latency?.p95 ?? null,
      mix: execution.workload.mix ? this.mixPipe.transform(execution.workload.mix) : 'not recorded',
    };
  }

  protected print(): void {
    this.openDetails();
    window.print();
  }
}

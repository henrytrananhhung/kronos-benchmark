import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import {
  catchError,
  EMPTY,
  exhaustMap,
  filter,
  Observable,
  switchMap,
  takeWhile,
  tap,
  timer,
} from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import { RunsService } from '../../../core/services/runs.service';
import { ConfirmationService } from '../../../shared/components/confirmation-dialog/confirmation.service';
import { DemoStartComponent } from '../../../shared/components/demo-start/demo-start.component';
import { GuideLinkComponent } from '../../../shared/components/guide-link/guide-link.component';
import { IssueListComponent } from '../../../shared/components/issue-list/issue-list.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatementsComponent } from '../../../shared/components/statements/statements.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary, keyReady } from '../../../shared/models/application.model';
import { RunProgress, StartRun, WorkerStatus } from '../../../shared/models/run.model';
import {
  officialSummary,
  setupStatement,
  Statement,
  trialStatement,
  trialSummary,
} from '../../../shared/utils/statements';
import { RunFormComponent } from '../components/run-form/run-form.component';
import { RunProgressComponent } from '../../../shared/components/run-progress/run-progress.component';

const POLL_MILLIS = 2_000;

/** Run Benchmark: starts a benchmark and follows it. The address contains the run, so a reload loses nothing. */
@Component({
  selector: 'kronos-benchmark-page',
  imports: [
    DemoStartComponent,
    GuideLinkComponent,
    IssueListComponent,
    MatFormFieldModule,
    MatSelectModule,
    MessageComponent,
    RouterLink,
    RunFormComponent,
    RunProgressComponent,
    StatementsComponent,
    StatusIndicatorComponent,
  ],
  templateUrl: './benchmark-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BenchmarkPageComponent {
  private readonly applicationsService = inject(ApplicationsService);
  private readonly runs = inject(RunsService);
  private readonly confirmation = inject(ConfirmationService);
  private readonly router = inject(Router);

  /** From the address. */
  readonly application = input<string>();
  readonly run = input<string>();

  protected readonly applications = signal<ApplicationSummary[] | null>(null);
  protected readonly worker = signal<WorkerStatus | null>(null);
  protected readonly progress = signal<RunProgress | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly connectionError = signal<ApiError | null>(null);
  protected readonly starting = signal(false);

  private readonly chosen = signal<string | null>(null);
  protected readonly selected = computed(() => {
    const applications = this.applications() ?? [];
    const id = this.chosen() ?? this.application();
    return applications.find((candidate) => candidate.id === id) ?? applications[0] ?? null;
  });
  protected readonly cleaning = computed(
    () => this.worker()?.blockedApplications.includes(this.selected()?.id ?? '') ?? false,
  );
  protected readonly otherRun = computed(() => {
    const active = this.worker()?.activeRunId ?? null;
    return active !== this.run() ? active : null;
  });
  /** The statements of My App, without previews: those need the setup, and are shown in its step "Review". */
  protected readonly statements = computed<Statement[]>(() => {
    const application = this.selected();
    if (!application) {
      return [];
    }
    const errors = application.issues.filter(({ severity }) => severity === 'ERROR');
    const missing = errors.filter((issue) => issue.missing !== null).length;
    const setup = (step: string, label: string) => ({
      label,
      route: ['/my-app/setup', step],
      query: { app: application.id },
    });
    return [
      {
        ...setupStatement(missing + (keyReady(application) ? 0 : 1), errors.length - missing),
        action: setup('review', 'Open “Review” under My App'),
      },
      {
        title: 'Can the requests be built?',
        status: 'NOT_APPLICABLE',
        label: 'Shown under My App',
        means: 'Kronos builds each request from the setup, without sending it.',
        doesNotMean: 'That your application accepts the requests.',
        at: null,
        action: setup('review', 'Open the previews'),
      },
      { ...trialSummary(application.lastRuns), action: setup('trial', 'Open the trial') },
      { ...officialSummary(application.lastRuns), action: null },
    ];
  });
  /** A trial is advised, never required: an official benchmark can start without one. */
  protected readonly trialAdvised = computed(() => {
    const application = this.selected();
    return application !== null && !trialStatement(application.lastRuns).current;
  });
  protected readonly obstacle = computed(() => {
    const application = this.selected();
    if (!application?.valid) {
      return 'Correct the configuration under My App first.';
    }
    if (!keyReady(application)) {
      return 'Enter the management key under My App first.';
    }
    if (this.worker()?.available === false) {
      return 'No worker is running.';
    }
    return this.otherRun() ? 'Another benchmark is running.' : null;
  });

  constructor() {
    const destroyed = inject(DestroyRef);
    this.applicationsService.findAll().subscribe({
      next: (applications) => this.applications.set(applications),
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
    timer(0, POLL_MILLIS)
      .pipe(
        filter(() => !this.run()),
        exhaustMap(() => this.quietly(this.runs.worker())),
        takeUntilDestroyed(destroyed),
      )
      .subscribe((worker) => this.worker.set(worker));
    toObservable(this.run)
      .pipe(
        tap(() => this.progress.set(null)),
        switchMap((runId) => (runId ? this.follow(runId) : EMPTY)),
        takeUntilDestroyed(destroyed),
      )
      .subscribe((progress) => this.progress.set(progress));
  }

  protected choose(id: string): void {
    this.chosen.set(id);
  }

  protected start(run: StartRun): void {
    this.error.set(null);
    this.starting.set(true);
    this.runs.start(run).subscribe({
      next: (progress) => {
        this.starting.set(false);
        this.open(progress.run.runId);
      },
      error: (error: unknown) => {
        this.starting.set(false);
        this.error.set(toApiError(error));
      },
    });
  }

  protected cancel(): void {
    this.confirmation
      .ask({
        title: 'Cancel this benchmark?',
        text: 'The load stops and the test data is removed. The result will be INCOMPLETE.',
        action: 'Cancel the benchmark',
        keep: 'Keep it running',
      })
      .pipe(
        filter(Boolean),
        switchMap(() => this.runs.cancel(this.run()!)),
      )
      .subscribe({
        next: (progress) => this.progress.set(progress),
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }

  protected open(runId: string | null): void {
    this.error.set(null);
    void this.router.navigate([], {
      queryParams: { run: runId, application: this.selected()?.id },
    });
  }

  private follow(runId: string): Observable<RunProgress> {
    return timer(0, POLL_MILLIS).pipe(
      exhaustMap(() => this.quietly(this.runs.find(runId))),
      takeWhile(({ run }) => run.state === 'QUEUED' || run.state === 'RUNNING', true),
    );
  }

  /** A failed question is asked again later. Only the notice stays until then. */
  private quietly<T>(call: Observable<T>): Observable<T> {
    return call.pipe(
      tap(() => this.connectionError.set(null)),
      catchError((error: unknown) => {
        this.connectionError.set(toApiError(error));
        return EMPTY;
      }),
    );
  }
}

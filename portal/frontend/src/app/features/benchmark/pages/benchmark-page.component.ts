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
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import {
  catchError,
  EMPTY,
  filter,
  finalize,
  Observable,
  startWith,
  Subject,
  switchMap,
  takeWhile,
  tap,
} from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';
import { ApplicationsService } from '~/core/services/applications.service';
import { showRemembered } from '~/core/services/latest';
import { RunsService } from '~/core/services/runs.service';
import { SessionService } from '~/core/services/session.service';
import { ConfirmationService } from '~/shared/components/confirmation-dialog/confirmation.service';
import { DemoStartComponent } from '~/shared/components/demo-start/demo-start.component';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { PendingCleanupComponent } from '~/shared/components/pending-cleanup/pending-cleanup.component';
import { BusyNoticeComponent } from '~/shared/components/busy-notice/busy-notice.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatementsComponent } from '~/shared/components/statements/statements.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import {
  ApplicationSummary,
  keyReady,
  sharedWithMe,
  targetObstacle,
  viewOnly,
} from '~/shared/models/application.model';
import { PendingCleanup, RunProgress, StartRun, WorkerStatus } from '~/shared/models/run.model';
import { pendingNear, startAfterCleanup } from '~/shared/utils/cleanup';
import {
  officialSummary,
  setupStatement,
  Statement,
  trialStatement,
  trialSummary,
} from '~/shared/utils/statements';
import { RunProgressComponent } from '~/shared/components/run-progress/run-progress.component';
import { poll } from '~/shared/utils/polling';
import { followWorker } from '~/shared/utils/worker';
import { ProblemComponent } from '~/shared/components/problem/problem.component';
import { RunFormComponent } from '../components/run-form/run-form.component';

const POLL_MILLIS = 2_000;
/** How often the applications are read again while the chosen one waits for the approval of its target. */
const TARGET_POLL_MILLIS = 5_000;

/** Run Benchmark: starts a benchmark and follows it. The address contains the run, so a reload loses nothing. */
@Component({
  selector: 'kronos-benchmark-page',
  imports: [
    BusyNoticeComponent,
    DemoStartComponent,
    GuideLinkComponent,
    MatCardModule,
    MatFormFieldModule,
    MatSelectModule,
    MessageComponent,
    PendingCleanupComponent,
    ProblemComponent,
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
  private readonly session = inject(SessionService).current();

  /** From the address. */
  readonly application = input<string>();
  readonly run = input<string>();

  /** The applications as an earlier visit has read them. The page shows them until this visit has its own answer. */
  private readonly remembered = this.applicationsService.latest();
  protected readonly applications = signal<ApplicationSummary[] | null>(null);
  /** Nothing starts on what is remembered: the setup, an approval or the role of the person may have changed. */
  protected readonly upToDate = computed(() => this.applications() !== this.remembered);
  protected readonly worker = signal<WorkerStatus | null>(this.runs.latestWorker());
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
  /**
   * Test data of other runs at the target of the chosen application, or of the run that could not start: a new run asks
   * to remove it first.
   */
  protected readonly inTheWay = computed<PendingCleanup[]>(() => {
    // A run that never started may name no application: the address of the page does.
    const current = this.run() ? this.progress()?.run : null;
    const id = current?.applicationId ?? this.selected()?.id;
    const address = current?.baseUrl ?? this.selected()?.baseUrl;
    return pendingNear(this.worker(), id, address, this.run());
  });
  /** Restarts following the run, after a cleanup was requested. */
  private readonly followAgain = new Subject<void>();
  /** The answer to the start, shown at once on the page of the new run. Used only once, because it grows old. */
  private startAnswer: RunProgress | null = null;
  /** Its own banner, because somebody else has to act. */
  protected readonly targetWaits = computed(() => {
    const application = this.selected();
    return (
      application?.target.status === 'WAITING' &&
      application.valid &&
      keyReady(application) &&
      targetObstacle(application, this.session()?.admin === true) !== null
    );
  });
  /** The statements of My App, without previews: those need the setup, and are shown in its step "Review". */
  protected readonly statements = computed<Statement[]>(() => {
    const application = this.selected();
    if (!application) {
      return [];
    }
    const errors = application.issues.filter(({ severity }) => severity === 'ERROR');
    const missing = errors.filter((issue) => issue.missing !== null).length;
    // Who may only run the application cannot open its setup.
    const runOnly = sharedWithMe(application);
    const setup = (step: string, label: string) =>
      runOnly ? null : { label, route: ['/my-app/setup', step], query: { app: application.id } };
    return [
      {
        ...setupStatement(missing + (keyReady(application) ? 0 : 1), errors.length - missing),
        action: setup('review', 'Open “Review” under My App'),
      },
      ...(runOnly
        ? []
        : [
            {
              title: 'Can the requests be built?',
              status: 'NOT_APPLICABLE',
              label: 'Shown under My App',
              means: 'Kronos builds each request from the setup, without sending it.',
              doesNotMean: 'That your application accepts the requests.',
              at: null,
              action: setup('review', 'Open the previews'),
            } as Statement,
          ]),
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
    const owner = application && sharedWithMe(application) ? 'Its owner has to ' : null;
    if (application && viewOnly(application)) {
      return 'As a viewer you can read the reports of this application, but not start runs.';
    }
    if (!application?.valid) {
      return owner
        ? `${owner}complete the setup first.`
        : 'Correct the configuration under My App first.';
    }
    if (!keyReady(application)) {
      return owner
        ? `${owner}enter the management key first.`
        : 'Enter the management key under My App first.';
    }
    const target = targetObstacle(application, this.session()?.admin === true);
    if (target) {
      return target;
    }
    if (this.worker()?.available === false) {
      return 'No worker is running.';
    }
    const worker = this.worker();
    return worker?.busy || (worker?.activeRunId && worker.activeRunId !== this.run())
      ? 'Kronos is busy with a benchmark, see above. You can start when it has ended.'
      : null;
  });

  constructor() {
    const destroyed = inject(DestroyRef);
    showRemembered(this.applicationsService.latest, this.applications);
    this.applicationsService.findAll().subscribe({
      next: (applications) => this.applications.set(applications),
      error: (error: unknown) => {
        this.applications.set(null);
        this.error.set(toApiError(error));
      },
    });
    // An administrator may approve the target meanwhile: read the applications again until it is approved.
    poll(TARGET_POLL_MILLIS, () => this.quietly(this.applicationsService.findAll()), {
      first: TARGET_POLL_MILLIS,
      when: () => this.selected()?.target.status === 'WAITING',
    })
      .pipe(takeUntilDestroyed(destroyed))
      .subscribe((applications) => this.applications.set(applications));
    // After a benchmark, the last runs have changed: show them, and allow the start, without a reload.
    followWorker(
      poll(POLL_MILLIS, () => this.quietly(this.runs.worker()), {
        when: () => !this.run() || this.progress()?.run.state === 'NOT_STARTED',
      }),
      this.worker,
      () => this.readApplications(),
    );
    toObservable(this.run)
      .pipe(
        tap((runId) => {
          this.progress.set(this.startAnswer?.run.runId === runId ? this.startAnswer : null);
          this.startAnswer = null;
        }),
        switchMap((runId) =>
          runId
            ? this.followAgain.pipe(
                startWith(undefined),
                switchMap(() => this.follow(runId)),
              )
            : EMPTY,
        ),
        takeUntilDestroyed(destroyed),
      )
      .subscribe((progress) => this.progress.set(progress));
  }

  protected choose(id: string): void {
    this.chosen.set(id);
  }

  /** Asks first when test data of earlier runs is in the way, see {@link startAfterCleanup}. */
  protected start(run: StartRun): void {
    this.error.set(null);
    this.starting.set(true);
    startAfterCleanup(this.runs, this.confirmation, run, () => this.starting.set(false))
      .pipe(finalize(() => this.starting.set(false)))
      .subscribe({
        next: (progress) => {
          this.startAnswer = progress;
          this.open(progress.run.runId);
        },
        error: (error: unknown) => {
          const refused = toApiError(error);
          this.error.set(refused);
          if (refused.code === 'TARGET_NOT_APPROVED') {
            this.readApplications();
          }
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

  /** The worker was asked to remove the test data of the shown run: follow it until it is done. */
  protected cleanupRequested(progress: RunProgress): void {
    this.progress.set(progress);
    this.followAgain.next();
  }

  protected open(runId: string | null): void {
    this.error.set(null);
    void this.router.navigate([], {
      queryParams: { run: runId, application: this.selected()?.id },
    });
  }

  private follow(runId: string): Observable<RunProgress> {
    return poll(POLL_MILLIS, () => this.quietly(this.runs.find(runId))).pipe(
      takeWhile(
        ({ run, pendingCleanup }) =>
          run.state === 'QUEUED' || run.state === 'RUNNING' || pendingCleanup?.state === 'CLEANING',
        true,
      ),
    );
  }

  private readApplications(): void {
    this.quietly(this.applicationsService.findAll()).subscribe((applications) =>
      this.applications.set(applications),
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

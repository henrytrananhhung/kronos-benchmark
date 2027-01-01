import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import {
  catchError,
  EMPTY,
  filter,
  finalize,
  Observable,
  of,
  pairwise,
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
import { openMonitoring } from '~/shared/components/monitoring-dialog/monitoring-dialog.component';
import { StatementsComponent } from '~/shared/components/statements/statements.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import {
  ApplicationSummary,
  keyReady,
  sharedWithMe,
  targetObstacle,
} from '~/shared/models/application.model';
import {
  PendingCleanup,
  Preset,
  RunProgress,
  StartReadiness,
  StartRun,
  WorkerStatus,
} from '~/shared/models/run.model';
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
import { explainReadiness } from '../components/readiness-dialog/readiness-dialog.component';
import { RunFormComponent } from '../components/run-form/run-form.component';
import { StartBarComponent } from '../components/start-bar/start-bar.component';
import { RunDraft } from '../services/run-draft';
import { setupState } from '../utils/readiness';

const POLL_MILLIS = 2_000;
/** How often the applications are read again while the chosen one waits for the approval of its target. */
const TARGET_POLL_MILLIS = 5_000;
/** How often the backend is asked again while something stops the start: somebody else may be correcting it. */
const READINESS_POLL_MILLIS = 10_000;

interface Question {
  applicationId: string;
  preset: Preset;
  state: string;
}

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
    StartBarComponent,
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
  private readonly dialog = inject(MatDialog);
  private readonly draft = inject(RunDraft);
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
  private readonly administers = computed(() => this.session()?.admin === true);
  protected readonly selected = computed(() => {
    const applications = this.applications() ?? [];
    const id = this.chosen() ?? this.application() ?? this.draft.application();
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
  /** Who has to approve the target, in a banner of its own, because somebody else has to act. */
  protected readonly targetWaits = computed(() => {
    const application = this.selected();
    return application?.target.status === 'WAITING' && application.valid && keyReady(application)
      ? targetObstacle(application, this.administers())
      : null;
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
  /** What the backend says about a start of the chosen application and workload. Null until it has answered. */
  protected readonly readiness = signal<StartReadiness | null>(null);
  protected readonly readinessProblem = signal<string | null>(null);
  /** When the reading of Google Cloud behind the last answer stops counting, by the clock of this browser. */
  private outdatedAt = Infinity;
  protected readonly form = viewChild(RunFormComponent);
  /** What the answer depends on, as far as this page knows it: when it changes, the backend is asked again. */
  private readonly question = computed<Question | null>(
    () => {
      const application = this.selected();
      if (this.run() || !application) {
        return null;
      }
      const worker = this.worker();
      return {
        applicationId: application.id,
        preset: this.draft.preset(),
        state: JSON.stringify([
          application.revision,
          application.keySaved,
          application.role,
          application.target.status,
          application.monitoring,
          worker?.available,
          worker?.busy,
          worker?.pendingCleanups?.length,
        ]),
      };
    },
    { equal: (one, other) => JSON.stringify(one) === JSON.stringify(other) },
  );
  /** Asks again although nothing on this page has changed, such as after a dialog. */
  private readonly askAgain = new Subject<void>();

  constructor() {
    const destroyed = inject(DestroyRef);
    effect(() => {
      const shown = this.selected();
      if (shown) {
        this.draft.application.set(shown.id);
      }
    });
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
    toObservable(this.question)
      .pipe(
        startWith(null),
        pairwise(),
        tap(([before, now]) => {
          // The answer for another application or workload says nothing about this one.
          if (before?.applicationId !== now?.applicationId || before?.preset !== now?.preset) {
            this.readiness.set(null);
          }
        }),
        switchMap(([, now]) =>
          now
            ? this.askAgain.pipe(
                startWith(undefined),
                switchMap(() => this.followReadiness(now)),
              )
            : EMPTY,
        ),
        takeUntilDestroyed(destroyed),
      )
      .subscribe();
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

  /**
   * Checks once more whether it can start, because an answer grows old. Then it asks when test data of earlier runs is in
   * the way, see {@link startAfterCleanup}. A refusal is explained where the person is, with everything that is open.
   */
  protected start(run: StartRun): void {
    this.error.set(null);
    this.starting.set(true);
    this.askReadiness(run.applicationId, run.preset)
      .pipe(
        switchMap((readiness) => {
          if (!readiness.ready) {
            this.explain();
            return EMPTY;
          }
          return startAfterCleanup(this.runs, this.confirmation, run, () =>
            this.starting.set(false),
          );
        }),
        finalize(() => this.starting.set(false)),
      )
      .subscribe({
        next: (progress) => {
          this.startAnswer = progress;
          this.open(progress.run.runId);
        },
        error: (error: unknown) => {
          const refused = toApiError(error);
          this.starting.set(false);
          this.explain(refused);
          if (refused.code === 'TARGET_NOT_APPROVED') {
            this.readApplications();
          }
        },
      });
  }

  /**
   * Shows everything that Kronos looks at before a start. The monitoring is corrected in its own dialog, and what is
   * still open afterwards is shown again.
   *
   * @param refusal why a start was just refused. Everything is then checked anew
   */
  protected explain(refusal: ApiError | null = null): void {
    const application = this.selected();
    if (!application) {
      return;
    }
    const preset = this.draft.preset();
    if (refusal) {
      this.readiness.set(null);
    }
    explainReadiness(this.dialog, {
      application,
      preset,
      refusal,
      readiness: this.readiness.asReadonly(),
      ask: (again) =>
        again ? this.checkAgain(application.id, preset) : this.askReadiness(application.id, preset),
    })
      .pipe(
        tap((place) => {
          if (!place) {
            this.askAgain.next();
          }
        }),
        filter(Boolean),
        switchMap(() =>
          openMonitoring(this.dialog, { application, administers: this.administers() }),
        ),
        tap(() => this.readApplications()),
        switchMap(() => this.askReadiness(application.id, preset)),
      )
      .subscribe({
        next: ({ ready }) => {
          if (!ready) {
            this.explain();
          }
        },
        error: () => this.askAgain.next(),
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

  /**
   * Asks whether a benchmark could start. When the backend says that the access to Google Cloud has to be checked again,
   * this asks for it. The backend does it once for everybody, and never by itself after a failure (decision 119).
   */
  private askReadiness(applicationId: string, preset: Preset): Observable<StartReadiness> {
    return this.runs.readiness(applicationId, preset).pipe(
      switchMap((readiness) =>
        readiness.accessCheck?.needed
          ? this.runs.checkAgain(applicationId, preset).pipe(catchError(() => of(readiness)))
          : of(readiness),
      ),
      tap((readiness) => this.showReadiness(readiness)),
    );
  }

  private checkAgain(applicationId: string, preset: Preset): Observable<StartReadiness> {
    return this.runs
      .checkAgain(applicationId, preset)
      .pipe(tap((readiness) => this.showReadiness(readiness)));
  }

  private showReadiness(readiness: StartReadiness): void {
    const before = this.readiness();
    this.readiness.set(readiness);
    this.readinessProblem.set(null);
    this.outdatedAt = readiness.accessCheck
      ? Date.now() + readiness.accessCheck.validForSeconds * 1_000
      : Infinity;
    if (before && setupState(before) !== setupState(readiness)) {
      this.readApplications();
    }
  }

  /**
   * Asks once, and then again and again for as long as something stops the start. "Ready" is asked again only when the
   * check of the access behind it is outdated, and only while somebody can see the page.
   */
  private followReadiness({ applicationId, preset }: Question): Observable<StartReadiness> {
    let asked = false;
    return poll(
      READINESS_POLL_MILLIS,
      () => {
        asked = true;
        return this.askReadiness(applicationId, preset).pipe(
          tap({ error: (error) => this.readinessProblem.set(toApiError(error).message) }),
        );
      },
      {
        when: () =>
          !asked ||
          this.readiness()?.ready !== true ||
          (Date.now() > this.outdatedAt && !document.hidden),
      },
    );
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

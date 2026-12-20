import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { RouterLink } from '@angular/router';
import {
  catchError,
  EMPTY,
  exhaustMap,
  filter,
  finalize,
  Observable,
  of,
  Subject,
  switchMap,
  takeWhile,
  tap,
  timer,
} from 'rxjs';
import { ApiError, toApiError } from '../../../../core/services/api-error';
import { ResultsService } from '../../../../core/services/results.service';
import { SessionService } from '../../../../core/services/session.service';
import { keyReady, targetObstacle } from '../../../../shared/models/application.model';
import { RunsService } from '../../../../core/services/runs.service';
import { WorkloadsService } from '../../../../core/services/workloads.service';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { DemoStartComponent } from '../../../../shared/components/demo-start/demo-start.component';
import { GuideLinkComponent } from '../../../../shared/components/guide-link/guide-link.component';
import { BusyNoticeComponent } from '../../../../shared/components/busy-notice/busy-notice.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { PendingCleanupComponent } from '../../../../shared/components/pending-cleanup/pending-cleanup.component';
import { RunProgressComponent } from '../../../../shared/components/run-progress/run-progress.component';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { RunResult } from '../../../../shared/models/result.model';
import { RunCases, RunProgress, WorkerStatus } from '../../../../shared/models/run.model';
import { runErrors } from '../../../../shared/utils/outcomes';
import { trialStatement } from '../../../../shared/utils/statements';
import { pendingNear, startAfterCleanup } from '../../../../shared/utils/cleanup';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { trialFindings } from '../../utils/trial-findings';
import { StepIntroComponent } from '../step-intro/step-intro.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

const POLL_MILLIS = 2_000;
/** How often a target that waits for its approval is asked again. */
const TARGET_POLL_MILLIS = 5_000;
const WORDS = {
  PASS: 'Passed',
  FAIL: 'Not passed',
  INCOMPLETE: 'Result incomplete',
  INVALID: 'Load not delivered',
};

/**
 * Step 5: what an integration trial does, an explicit start, its progress and what it showed for each API. It uses
 * the run API, the worker and result.json like every other run. Nothing is sent before "Start the trial".
 */
@Component({
  selector: 'kronos-trial-section',
  imports: [
    DatePipe,
    DemoStartComponent,
    GuideLinkComponent,
    MatButtonModule,
    MatCardModule,
    BusyNoticeComponent,
    MessageComponent,
    PendingCleanupComponent,
    RouterLink,
    RunProgressComponent,
    StatusIndicatorComponent,
    StepBarComponent,
    StepIntroComponent,
  ],
  templateUrl: './trial-section.component.html',
  styleUrl: './trial-section.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class TrialSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);
  private readonly runs = inject(RunsService);
  private readonly results = inject(ResultsService);
  private readonly confirmation = inject(ConfirmationService);
  private readonly session = toSignal(
    inject(SessionService)
      .me()
      .pipe(catchError(() => of(null))),
  );

  /** The trial on the screen, from the address of the page. */
  readonly run = input<string>();

  /** The fixed size of a trial, from Java. */
  protected readonly settings = toSignal(
    inject(WorkloadsService)
      .settings()
      .pipe(catchError(() => of(null))),
  );
  protected readonly worker = signal<WorkerStatus | null>(null);
  protected readonly progress = signal<RunProgress | null>(null);
  protected readonly result = signal<RunResult | null>(null);
  /** The response cases the shown trial tested, and whether the saved setup has changed since. */
  protected readonly cases = signal<RunCases | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly starting = signal(false);

  protected readonly last = computed(() => trialStatement(this.store.summary()?.lastRuns ?? []));
  /** The run on the screen, or else the last trial. */
  protected readonly shown = computed(() => this.run() ?? this.last().run?.runId ?? null);
  /** Whether the trial on the screen still belongs to the saved setup. Unknown while it runs. */
  protected readonly outdated = computed(() => {
    const runId = this.shown();
    const cases = this.cases();
    if (cases && cases.runId === runId) {
      return cases.outdated;
    }
    return this.store.summary()?.lastRuns.find((run) => run.runId === runId)?.outdated ?? false;
  });
  protected readonly active = computed(() => {
    const state = this.progress()?.run.state;
    return state === 'QUEUED' || state === 'RUNNING';
  });
  protected readonly baseUrl = computed(() => this.store.textAt(['application', 'baseUrl']));
  /** What has to happen before a trial can start, or null. */
  protected readonly obstacle = computed(() => {
    const summary = this.store.summary();
    if (!summary || this.store.dirty()) {
      return 'Save your changes first. A trial uses the saved setup.';
    }
    if (!summary.valid) {
      return 'The setup is not complete yet. The step “Review” shows what is open.';
    }
    if (!keyReady(summary)) {
      return 'Enter the management key in the step “Connection” first.';
    }
    const target = targetObstacle(summary, this.session()?.admin === true);
    if (target) {
      return target;
    }
    const worker = this.worker();
    if (worker?.available === false) {
      return 'No worker is running. Start it with docker compose up -d runner.';
    }
    if (worker?.activeRunId || worker?.busy) {
      return 'Kronos is busy with a benchmark, see above. You can start the trial when it has ended.';
    }
    return null;
  });
  /** A title that makes the reason stand out where it needs somebody else. */
  protected readonly obstacleHeading = computed(() =>
    this.store.summary()?.target.status === 'WAITING' && !this.store.dirty()
      ? 'Waiting for target approval'
      : null,
  );
  /** Test data of other runs at this target. A start asks to remove it first. */
  protected readonly inTheWay = computed(() =>
    pendingNear(
      this.worker(),
      this.store.summary()?.id,
      this.store.summary()?.baseUrl,
      this.shown(),
    ),
  );
  private readonly followCleanup = new Subject<string>();
  protected readonly verdict = computed(() => {
    const result = this.result();
    if (!result) {
      return '';
    }
    // Errors never change the verdict when the stored state is right (decision 103), so the words name them.
    const errors = runErrors(result);
    return result.verdict === 'PASS' && errors > 0
      ? `Passed, with ${errors} ${errors === 1 ? 'error' : 'errors'}`
      : WORDS[result.verdict];
  });
  private readonly casesKey = computed(() => {
    const runId = this.result()?.runId;
    return runId ? { runId, summary: this.store.summary() } : null;
  });
  protected readonly findings = computed(() => {
    const result = this.result();
    const cases = this.cases();
    return result ? trialFindings(result, cases?.runId === result.runId ? cases : null) : null;
  });
  /** Whether an older result lacks a number of the table. */
  protected readonly incomplete = computed(
    () => this.findings()?.operations.some(({ unavailable }) => unavailable.length > 0) ?? false,
  );

  constructor() {
    const destroyed = inject(DestroyRef);
    timer(0, POLL_MILLIS)
      .pipe(
        filter(() => !this.active()),
        exhaustMap(() => this.runs.worker().pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(destroyed),
      )
      .subscribe((worker) => {
        const ended = this.worker()?.busy === true && !worker.busy;
        this.worker.set(worker);
        // Somebody else's run has ended: its result may be the last trial now.
        if (ended) {
          this.store.refreshSummary().subscribe({ error: () => undefined });
        }
      });
    toObservable(this.shown)
      .pipe(
        tap(() => {
          this.progress.set(null);
          this.result.set(null);
          this.cases.set(null);
        }),
        switchMap((runId) => (runId ? this.follow(runId) : EMPTY)),
        takeUntilDestroyed(destroyed),
      )
      .subscribe();
    // The cases belong to the run, but whether it is outdated depends on the saved setup: ask again after a save.
    toObservable(this.casesKey)
      .pipe(
        switchMap((key) =>
          key ? this.runs.cases(key.runId).pipe(catchError(() => of(null))) : of(null),
        ),
        takeUntilDestroyed(destroyed),
      )
      .subscribe((cases) => this.cases.set(cases));
    this.followCleanup
      .pipe(
        switchMap((runId) =>
          timer(POLL_MILLIS, POLL_MILLIS).pipe(
            exhaustMap(() => this.runs.find(runId).pipe(catchError(() => EMPTY))),
            takeWhile((progress) => progress.pendingCleanup?.state === 'CLEANING', true),
          ),
        ),
        takeUntilDestroyed(destroyed),
      )
      .subscribe((progress) => this.progress.set(progress));
    // An administrator may approve the target in another tab or on another computer: ask again until it is approved.
    timer(0, TARGET_POLL_MILLIS)
      .pipe(
        filter(() => this.store.summary()?.target.status === 'WAITING'),
        exhaustMap(() => this.store.refreshSummary().pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(destroyed),
      )
      .subscribe();
  }

  /** The user's explicit decision. Nothing before this sends a request to the application. */
  protected start(): void {
    const id = this.store.summary()?.id;
    if (!id || this.obstacle()) {
      return;
    }
    this.error.set(null);
    this.starting.set(true);
    startAfterCleanup(this.runs, this.confirmation, { applicationId: id, preset: 'trial' }, () =>
      this.starting.set(false),
    )
      .pipe(finalize(() => this.starting.set(false)))
      .subscribe({
        next: (progress) => this.flow.go('trial', { trial: progress.run.runId }),
        error: (error: unknown) => {
          const refused = toApiError(error);
          this.error.set(refused);
          if (refused.code === 'TARGET_NOT_APPROVED') {
            // The page showed an older state of the target: show the one that counts.
            this.store.refreshSummary().subscribe({ error: () => undefined });
          }
        },
      });
  }

  /** The worker was asked to remove the test data of the shown trial: follow it until it is done. */
  protected cleanupRequested(progress: RunProgress): void {
    this.progress.set(progress);
    this.followCleanup.next(progress.run.runId);
  }

  protected cancel(): void {
    const runId = this.shown();
    this.confirmation
      .ask({
        title: 'Cancel the trial?',
        text: 'The requests stop and the test data is removed. The result will be INCOMPLETE.',
        action: 'Cancel the trial',
        keep: 'Keep it running',
      })
      .pipe(
        filter(Boolean),
        switchMap(() => this.runs.cancel(runId!)),
      )
      .subscribe({
        next: (progress) => this.progress.set(progress),
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }

  protected close(): void {
    this.flow.go('trial');
  }

  /** Follows the run until it has finished, then reads its result.json and the new state of the application. */
  private follow(runId: string): Observable<unknown> {
    return timer(0, POLL_MILLIS).pipe(
      exhaustMap(() => this.runs.find(runId).pipe(catchError(() => EMPTY))),
      tap((progress) => this.progress.set(progress)),
      takeWhile(({ run }) => run.state === 'QUEUED' || run.state === 'RUNNING', true),
      filter(({ run }) => run.state === 'FINISHED'),
      switchMap(() => this.results.find(runId).pipe(catchError(() => of(null)))),
      tap((result) => this.result.set(result)),
      switchMap(() => this.store.refreshSummary().pipe(catchError(() => EMPTY))),
    );
  }
}

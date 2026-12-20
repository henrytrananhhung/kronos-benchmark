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
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatMenuModule } from '@angular/material/menu';
import { MatRadioModule } from '@angular/material/radio';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, exhaustMap, Observable, of, timer } from 'rxjs';
import { toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import { RunsService } from '../../../core/services/runs.service';
import { SessionService } from '../../../core/services/session.service';
import { AppIdentityComponent } from '../../../shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '../../../shared/components/pending-cleanup/pending-cleanup.component';
import { BusyNoticeComponent } from '../../../shared/components/busy-notice/busy-notice.component';
import { DemoStartComponent } from '../../../shared/components/demo-start/demo-start.component';
import { IssueListComponent } from '../../../shared/components/issue-list/issue-list.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import {
  ApplicationSummary,
  DemoMode,
  keyReady,
  sharedWithMe,
} from '../../../shared/models/application.model';
import { RunProgress, WorkerStatus } from '../../../shared/models/run.model';
import {
  MonitoringDialogComponent,
  MonitoringDialogData,
} from '../components/monitoring-dialog/monitoring-dialog.component';
import { ShareDialogComponent } from '../components/share-dialog/share-dialog.component';
import { ConfigurationStore } from '../services/configuration.store';
import { SetupFlow } from '../services/setup-flow.service';
import { ENTRY_STEPS, firstOpenStep, openPoints, stepState } from '../utils/setup';
import { officialStatements, trialStatement } from '../../../shared/utils/statements';

const POLL_MILLIS = 5_000;
const DEMO = { example: 'standard-seed', id: 'mock-standard' };
const MODES: { mode: DemoMode; label: string; explanation: string }[] = [
  {
    mode: 'SYNCHRONOUS',
    label: 'Synchronous',
    explanation: 'Every response already contains the result.',
  },
  {
    mode: 'ASYNCHRONOUS',
    label: 'Asynchronous',
    explanation: 'Reservations and deposits are accepted first. Their result follows later.',
  },
  {
    mode: 'HYBRID',
    label: 'Hybrid',
    explanation:
      'Reservations are accepted first, and their result follows later. Deposits and refusals are answered at once.',
  },
];

/** My App: three ways to begin, and all saved applications with the next sensible action. */
@Component({
  selector: 'kronos-start-page',
  imports: [
    AppIdentityComponent,
    DatePipe,
    DemoStartComponent,
    IssueListComponent,
    MatButtonModule,
    MatCardModule,
    MatMenuModule,
    MatRadioModule,
    MessageComponent,
    PendingCleanupComponent,
    RouterLink,
    StatusIndicatorComponent,
    BusyNoticeComponent,
  ],
  templateUrl: './start-page.component.html',
  styleUrl: './start-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StartPageComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);
  private readonly applications = inject(ApplicationsService);
  private readonly runs = inject(RunsService);

  protected readonly worker = signal<WorkerStatus | null>(null);

  private readonly session = toSignal(
    inject(SessionService)
      .me()
      .pipe(catchError(() => of(null))),
  );
  /** Administrators of a shared Kronos see the applications of everybody, and approve their targets. */
  protected readonly administers = computed(
    () => this.session()?.mode === 'IAP' && this.session()?.admin === true,
  );
  /** Applications can be shared only in a shared Kronos. */
  protected readonly inCloud = computed(() => this.session()?.mode === 'IAP');
  private readonly dialog = inject(MatDialog);

  protected readonly modes = MODES;
  protected readonly mode = signal<DemoMode>('SYNCHRONOUS');
  protected readonly chosen = computed(() => MODES.find(({ mode }) => mode === this.mode())!);
  /** What the portal offers. Undefined until it has answered, null when it did not. */
  protected readonly demo = toSignal(this.applications.demo().pipe(catchError(() => of(null))));
  protected readonly chosenId = computed(
    () => this.demo()?.modes.find(({ mode }) => mode === this.mode())?.id,
  );

  protected readonly unsaved = computed(() => this.store.opened() && this.store.dirty());
  protected readonly unsavedName = computed(
    () => this.store.textAt(['application', 'name']) || 'your new application',
  );
  protected readonly hasShared = computed(() => (this.flow.saved() ?? []).some(sharedWithMe));
  protected readonly rows = computed(() =>
    (this.flow.saved() ?? []).map((application) => {
      const points = openPoints(application.issues);
      const complete = ENTRY_STEPS.filter(
        (step) => stepState(step, points, keyReady(application)).kind === 'done',
      ).length;
      const trial = trialStatement(application.lastRuns);
      const open = firstOpenStep(application.issues, keyReady(application));
      const sharedWith = application.sharedWith?.length ?? 0;
      return {
        application,
        /** The owner only lets this person run it. */
        runOnly: sharedWithMe(application),
        sharing:
          sharedWith === 0
            ? null
            : `Shared with ${sharedWith} ${sharedWith === 1 ? 'person' : 'people'}`,
        open,
        setup:
          open === null
            ? { status: 'OK', label: 'Complete' }
            : {
                status: 'INCOMPLETE',
                label: `${complete} of ${ENTRY_STEPS.length} steps complete`,
              },
        trial,
        official: officialStatements(application.lastRuns),
        pending: (this.worker()?.pendingCleanups ?? []).filter(
          ({ applicationId }) => applicationId === application.id,
        ),
        busy: this.busyRow(application.id),
      };
    }),
  );

  constructor() {
    this.flow.error.set(null);
    this.flow.refresh();
    timer(0, POLL_MILLIS)
      .pipe(
        exhaustMap(() => this.quietly(this.runs.worker())),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((worker) => {
        const ended = this.worker()?.busy === true && !worker.busy;
        this.worker.set(worker);
        // The last runs of the applications have changed: show their results without a reload.
        if (ended) {
          this.flow.refresh();
        }
      });
  }

  /** The run that keeps Kronos busy, when it is one of this application and the person may know it. */
  private busyRow(applicationId: string): { queued: boolean; label: string } | null {
    const run = this.worker()?.busyWith;
    if (!this.worker()?.busy || !run || run.applicationId !== applicationId) {
      return null;
    }
    const who = run.yours ? 'you' : (run.startedBy ?? 'another person');
    return {
      queued: run.queued,
      label: run.queued
        ? `Benchmark by ${who} waits to start`
        : `Benchmark by ${who} is running now`,
    };
  }

  /** Asked again at the next poll. */
  private quietly<T>(call: Observable<T>): Observable<T> {
    return call.pipe(catchError(() => EMPTY));
  }

  /** The worker was asked to clean up: show it at once, without waiting for the next poll. */
  protected cleanupRequested(progress: RunProgress): void {
    const pending = progress.pendingCleanup;
    const worker = this.worker();
    if (pending && worker) {
      this.worker.set({
        ...worker,
        pendingCleanups: worker.pendingCleanups.map((entry) =>
          entry.runId === pending.runId ? pending : entry,
        ),
      });
    }
  }

  /**
   * The portal creates the demo with the mock's key when it may, and opens it at the review. A demo that exists is
   * opened as it is. Without that ability, the demo is the published example, and its key is entered once.
   */
  protected openDemo(): void {
    this.flow.error.set(null);
    if (!this.demo()?.available) {
      this.openExample();
      return;
    }
    this.applications.openDemo(this.mode()).subscribe({
      next: ({ summary }) => this.flow.open(summary, 'review'),
      error: (error: unknown) => this.flow.error.set(toApiError(error)),
    });
  }

  private openExample(): void {
    const saved = this.flow.saved()?.find(({ id }) => id === DEMO.id);
    if (saved) {
      this.flow.open(saved, 'connection');
      return;
    }
    this.applications.examples().subscribe({
      next: (examples) => {
        const demo = examples.find(({ id }) => id === DEMO.example);
        if (demo) {
          this.flow.startWith(demo.configuration);
        }
      },
      error: (error: unknown) => this.flow.error.set(toApiError(error)),
    });
  }

  protected importFile(field: HTMLInputElement): void {
    const file = field.files?.[0];
    field.value = '';
    if (file) {
      void file.text().then((text) => this.flow.startWith(text));
    }
  }

  /** Asks the backend who may run the application, and reads the list again afterwards. */
  protected share(application: ApplicationSummary): void {
    this.dialog
      .open(ShareDialogComponent, { data: application, width: '36rem' })
      .afterClosed()
      .subscribe(() => this.flow.refresh());
  }

  /** The optional monitoring of the Google Cloud resources. Administrators also approve the project there. */
  protected monitor(application: ApplicationSummary): void {
    const data: MonitoringDialogData = { application, administers: this.administers() };
    this.dialog
      .open(MonitoringDialogComponent, { data, width: '48rem', maxWidth: '95vw' })
      .afterClosed()
      .subscribe(() => this.flow.refresh());
  }

  protected continueWith(application: ApplicationSummary): void {
    const step = firstOpenStep(application.issues, keyReady(application));
    this.flow.open(application, step ?? 'review');
  }
}

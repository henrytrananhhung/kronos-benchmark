import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatMenuModule } from '@angular/material/menu';
import { MatRadioModule } from '@angular/material/radio';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import { DemoStartComponent } from '../../../shared/components/demo-start/demo-start.component';
import { IssueListComponent } from '../../../shared/components/issue-list/issue-list.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary, DemoMode, keyReady } from '../../../shared/models/application.model';
import { ConfigurationStore } from '../services/configuration.store';
import { SetupFlow } from '../services/setup-flow.service';
import { ENTRY_STEPS, firstOpenStep, openPoints, stepState } from '../utils/setup';
import { officialStatements, trialStatement } from '../../../shared/utils/statements';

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
    DatePipe,
    DemoStartComponent,
    IssueListComponent,
    MatButtonModule,
    MatCardModule,
    MatMenuModule,
    MatRadioModule,
    MessageComponent,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './start-page.component.html',
  styleUrl: './start-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StartPageComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);
  private readonly applications = inject(ApplicationsService);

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
  protected readonly rows = computed(() =>
    (this.flow.saved() ?? []).map((application) => {
      const points = openPoints(application.issues);
      const complete = ENTRY_STEPS.filter(
        (step) => stepState(step, points, keyReady(application)).kind === 'done',
      ).length;
      const trial = trialStatement(application.lastRuns);
      const open = firstOpenStep(application.issues, keyReady(application));
      return {
        application,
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
      };
    }),
  );

  constructor() {
    this.flow.error.set(null);
    this.flow.refresh();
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

  protected continueWith(application: ApplicationSummary): void {
    const step = firstOpenStep(application.issues, keyReady(application));
    this.flow.open(application, step ?? 'review');
  }
}

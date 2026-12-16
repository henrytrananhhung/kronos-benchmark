import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatMenuModule } from '@angular/material/menu';
import { RouterLink } from '@angular/router';
import { map, of, switchMap } from 'rxjs';
import { toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import { IssueListComponent } from '../../../shared/components/issue-list/issue-list.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary, keyReady } from '../../../shared/models/application.model';
import { ConfigurationStore } from '../services/configuration.store';
import { SetupFlow } from '../services/setup-flow.service';
import { ENTRY_STEPS, firstOpenStep, openPoints, stepState } from '../utils/setup';
import { officialStatements, trialStatement } from '../../../shared/utils/statements';

const DEMO = { example: 'standard-seed', id: 'mock-standard' };

/** My App: three ways to begin, and all saved applications with the next sensible action. */
@Component({
  selector: 'kronos-start-page',
  imports: [
    DatePipe,
    IssueListComponent,
    MatButtonModule,
    MatCardModule,
    MatMenuModule,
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
    this.applications
      .demo()
      .pipe(
        switchMap(({ available }) =>
          available ? this.applications.openDemo().pipe(map(({ summary }) => summary)) : of(null),
        ),
      )
      .subscribe({
        next: (demo) => (demo ? this.flow.open(demo, 'review') : this.openExample()),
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

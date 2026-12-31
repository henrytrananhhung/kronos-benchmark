import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import { ApiError, toApiError } from '~/core/services/api-error';
import { IssueListComponent } from '~/shared/components/issue-list/issue-list.component';
import { JsonEditorComponent } from '~/shared/components/json-editor/json-editor.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { ProblemComponent } from '~/shared/components/problem/problem.component';
import { ApplicationSummary } from '~/shared/models/application.model';
import { ApisSectionComponent } from '../components/apis-section/apis-section.component';
import { ConnectionSectionComponent } from '../components/connection-section/connection-section.component';
import { ReviewSectionComponent } from '../components/review-section/review-section.component';
import { SeedSectionComponent } from '../components/seed-section/seed-section.component';
import { SetupStepsComponent } from '../components/setup-steps/setup-steps.component';
import { TrialSectionComponent } from '../components/trial-section/trial-section.component';
import { ApplicationActions } from '../services/application-actions.service';
import { ConfigurationStore } from '../services/configuration.store';
import { SetupFlow } from '../services/setup-flow.service';
import { STEPS } from '../utils/setup';

/** Somebody has saved the application since it was opened here. */
const CHANGED_ELSEWHERE = 'CHANGED_ELSEWHERE';

/** The setup of one application. The address names the step and the application, so reloading the page works. */
@Component({
  selector: 'kronos-setup-page',
  imports: [
    ApisSectionComponent,
    ConnectionSectionComponent,
    DatePipe,
    IssueListComponent,
    JsonEditorComponent,
    MatButtonModule,
    MessageComponent,
    ProblemComponent,
    ReviewSectionComponent,
    RouterLink,
    SeedSectionComponent,
    SetupStepsComponent,
    TrialSectionComponent,
  ],
  templateUrl: './setup-page.component.html',
  styleUrl: './setup-page.component.scss',
  providers: [ApplicationActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'warnBeforeLeaving($event)' },
})
export class SetupPageComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);
  private readonly actions = inject(ApplicationActions);
  private readonly router = inject(Router);

  readonly step = input.required<string>();
  /** ID of a saved application. */
  readonly app = input<string>();
  readonly api = input<string>();
  readonly part = input<string>();
  /** The integration trial that is shown in the step "Integration trial". */
  readonly trial = input<string>();

  private readonly content = viewChild<ElementRef<HTMLElement>>('content');
  protected readonly changedElsewhere = CHANGED_ELSEWHERE;
  protected readonly jsonMode = signal(false);
  /**
   * A short problem of saving is shown in the action bar, beside the button that was pressed. Problems with a list of
   * reasons or with an action, and every problem in the JSON editor, which has no action bar, are shown here.
   */
  protected readonly problem = computed(() => {
    const error = this.flow.error();
    const own =
      error && (this.jsonMode() || error.issues.length > 0 || error.code === CHANGED_ELSEWHERE)
        ? error
        : null;
    return own ?? this.store.previewError();
  });
  protected readonly loadError = signal<ApiError | null>(null);

  protected readonly name = computed(
    () => this.store.textAt(['application', 'name']) || 'New application',
  );
  protected readonly state = computed(() => {
    if (this.store.dirty()) {
      return this.store.summary() ? 'Changes not saved' : 'Not saved yet';
    }
    return 'Saved';
  });

  constructor() {
    effect(() => {
      const id = this.app();
      const step = this.step();
      untracked(() => {
        // A message belongs to the step in which it appeared.
        this.flow.error.set(null);
        this.show(id, step);
      });
    });
    // The button that was pressed disappears with its step, so the focus goes to the new content.
    let shown: string | null = null;
    effect(() => {
      const place = [this.step(), this.part(), this.api()].join();
      if (shown !== null && shown !== place) {
        untracked(this.content)?.nativeElement.focus({ preventScroll: true });
      }
      shown = place;
    });
    if (this.flow.saved() === null) {
      this.flow.refresh();
    }
  }

  protected manage(application: ApplicationSummary): void {
    this.actions.manage(application, () => this.flow.exportOpen());
  }

  protected warnBeforeLeaving(event: BeforeUnloadEvent): void {
    if (this.store.opened() && this.store.dirty()) {
      event.preventDefault();
    }
  }

  private show(id: string | undefined, step: string): void {
    if (!STEPS.some((known) => known.id === step)) {
      void this.router.navigate(['/my-app/setup', STEPS[0].id], { queryParams: { app: id } });
      return;
    }
    if (id === undefined) {
      // For example after reloading the page of an application that was never saved.
      if (!this.store.opened()) {
        void this.router.navigate(['/my-app']);
      }
      return;
    }
    if (id !== this.store.summary()?.id) {
      this.loadError.set(null);
      this.store.open(id).subscribe({
        next: ({ configuration }) => {
          if (configuration === null) {
            // Shared with this person for running only: trials and benchmarks start under Run Benchmark.
            void this.router.navigate(['/run'], { queryParams: { application: id } });
          }
        },
        error: (error: unknown) => {
          this.store.close();
          this.loadError.set(toApiError(error));
        },
      });
    }
  }
}

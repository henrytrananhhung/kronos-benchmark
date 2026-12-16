import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatMenuModule } from '@angular/material/menu';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { RouterLink } from '@angular/router';
import { forkJoin, Observable, of, Subscription } from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import { ConfirmationService } from '../../../shared/components/confirmation-dialog/confirmation.service';
import { IssueListComponent } from '../../../shared/components/issue-list/issue-list.component';
import { JsonEditorComponent } from '../../../shared/components/json-editor/json-editor.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary, ExampleConfiguration } from '../../../shared/models/application.model';
import { ConnectionSectionComponent } from '../components/connection-section/connection-section.component';
import { OperationSectionComponent } from '../components/operation-section/operation-section.component';
import { ReviewSectionComponent } from '../components/review-section/review-section.component';
import { SeedSectionComponent } from '../components/seed-section/seed-section.component';
import { ConfigurationStore } from '../services/configuration.store';
import { issuesOf, sectionOf, SECTIONS } from '../utils/sections';

/** My App: describes one application to Kronos, with forms or as JSON. */
@Component({
  selector: 'kronos-application-page',
  imports: [
    ConnectionSectionComponent,
    IssueListComponent,
    JsonEditorComponent,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatMenuModule,
    MatSelectModule,
    MatTabsModule,
    MessageComponent,
    OperationSectionComponent,
    ReviewSectionComponent,
    RouterLink,
    SeedSectionComponent,
    StatusIndicatorComponent,
  ],
  templateUrl: './application-page.component.html',
  styleUrl: './application-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'warnBeforeLeaving($event)' },
})
export class ApplicationPageComponent {
  protected readonly store = inject(ConfigurationStore);
  private readonly applications = inject(ApplicationsService);
  private readonly confirmation = inject(ConfirmationService);

  protected readonly saved = signal<ApplicationSummary[]>([]);
  protected readonly examples = signal<ExampleConfiguration[]>([]);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly mode = signal<'visual' | 'json'>('visual');
  protected readonly tab = signal(0);

  private loading?: Subscription;

  protected readonly openedId = computed(() => this.store.summary()?.id ?? null);
  protected readonly tabs = computed(() =>
    SECTIONS.map((section, index) => {
      const issues = issuesOf(index, this.store.issues());
      return { label: section.label, count: issues.length };
    }),
  );
  protected readonly state = computed(() => {
    const errors = this.store.errorCount();
    if (errors > 0) {
      return { status: 'FAIL', label: errors === 1 ? '1 error' : `${errors} errors` };
    }
    return this.store.preview()
      ? { status: 'OK', label: 'Configuration is valid' }
      : { status: 'NOT_VERIFIED', label: 'Not checked yet' };
  });

  constructor() {
    forkJoin({
      saved: this.applications.findAll(),
      examples: this.applications.examples(),
    }).subscribe({
      next: ({ saved, examples }) => {
        this.saved.set(saved);
        this.examples.set(examples);
        if (!this.store.opened() && saved.length > 0) {
          this.load(saved[0].id);
        }
      },
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
  }

  protected open(id: string): void {
    this.unlessUnsaved(() => this.load(id));
  }

  protected startFrom(example: ExampleConfiguration): void {
    this.unlessUnsaved(() => {
      this.clear();
      this.store.start(example.configuration, this.examples(), example.seedResponse);
      this.notice.set('This is an example. Change the name, the ID and the address, then save it.');
      this.tab.set(0);
    });
  }

  protected importFile(field: HTMLInputElement): void {
    const file = field.files?.[0];
    field.value = '';
    if (file) {
      this.unlessUnsaved(() => {
        void file.text().then((text) => {
          this.clear();
          this.store.start(text, this.examples());
          this.notice.set(`"${file.name}" is open. It is not saved yet.`);
        });
      });
    }
  }

  /** Exactly the text on the screen. Keys and sample answers are not part of it. */
  protected exportFile(): void {
    const url = URL.createObjectURL(new Blob([this.store.text()], { type: 'application/json' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `${this.store.textAt(['application', 'id']) || 'configuration'}.json`;
    link.click();
    URL.revokeObjectURL(url);
  }

  protected save(): void {
    const id = this.store.textAt(['application', 'id']);
    const replaces = id !== this.openedId() && this.saved().find((other) => other.id === id);
    const confirmed: Observable<boolean> = replaces
      ? this.confirmation.ask({
          title: 'Replace a saved application?',
          text: `"${replaces.name}" is already saved with the ID ${id}.`,
          action: 'Replace it',
          keep: 'Go back',
        })
      : of(true);
    confirmed.subscribe((yes) => {
      if (yes) {
        this.saveNow();
      }
    });
  }

  protected showIssue(location: string): void {
    this.mode.set('visual');
    this.tab.set(sectionOf(location));
  }

  protected issuesOfTab(index: number) {
    return issuesOf(index, this.store.issues());
  }

  protected warnBeforeLeaving(event: BeforeUnloadEvent): void {
    if (this.store.opened() && this.store.dirty()) {
      event.preventDefault();
    }
  }

  private saveNow(): void {
    this.clear();
    this.busy.set(true);
    this.store.save().subscribe({
      next: (application) => {
        this.busy.set(false);
        this.saved.update((list) => [
          ...list.filter((other) => other.id !== application.summary.id),
          application.summary,
        ]);
        this.notice.set(
          application.summary.valid
            ? 'Saved.'
            : 'Saved. A benchmark needs a configuration without errors.',
        );
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(toApiError(error));
      },
    });
  }

  private load(id: string): void {
    this.clear();
    this.loading = this.store.open(id, this.examples()).subscribe({
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
  }

  private unlessUnsaved(action: () => void): void {
    if (!this.store.opened() || !this.store.dirty()) {
      action();
      return;
    }
    this.confirmation
      .ask({
        title: 'Discard your changes?',
        text: 'The open configuration has changes that are not saved.',
        action: 'Discard them',
        keep: 'Keep editing',
      })
      .subscribe((confirmed) => confirmed && action());
  }

  /** Also stops loading, so that a late answer never replaces what was opened after it. */
  private clear(): void {
    this.loading?.unsubscribe();
    this.error.set(null);
    this.notice.set(null);
  }
}

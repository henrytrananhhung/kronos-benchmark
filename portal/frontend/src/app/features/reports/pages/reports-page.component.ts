import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { RunsService } from '../../../core/services/runs.service';
import { GuideLinkComponent } from '../../../shared/components/guide-link/guide-link.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { RunSummary } from '../../../shared/models/run.model';

/** Reports: every run with its result, the newest first. */
@Component({
  selector: 'kronos-reports-page',
  imports: [
    DatePipe,
    GuideLinkComponent,
    MatFormFieldModule,
    MatSelectModule,
    MessageComponent,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './reports-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportsPageComponent {
  protected readonly runs = signal<RunSummary[] | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly filter = signal('');

  protected readonly applications = computed(() => {
    const names = new Map<string, string>();
    for (const run of this.runs() ?? []) {
      if (run.applicationId && !names.has(run.applicationId)) {
        names.set(run.applicationId, run.applicationName ?? run.applicationId);
      }
    }
    return [...names].map(([id, name]) => ({ id, name }));
  });
  protected readonly shown = computed(() =>
    (this.runs() ?? []).filter((run) => !this.filter() || run.applicationId === this.filter()),
  );

  constructor() {
    inject(RunsService)
      .findAll()
      .subscribe({
        next: (runs) => this.runs.set(runs),
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }
}

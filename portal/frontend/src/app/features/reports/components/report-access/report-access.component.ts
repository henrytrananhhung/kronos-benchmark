import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { filter, switchMap } from 'rxjs';
import { toApiError } from '~/core/services/api-error';
import { RunsService } from '~/core/services/runs.service';
import { SessionService } from '~/core/services/session.service';
import { ConfirmationService } from '~/shared/components/confirmation-dialog/confirmation.service';
import { MessageComponent } from '~/shared/components/message/message.component';
import { RunProgress, RunSummary } from '~/shared/models/run.model';
import { PortalCall } from '~/shared/utils/portal-call';

/**
 * Who may read a report, and its deletion. The owner and administrators share it; only administrators delete it.
 * Locally one person works alone, so nothing is said about sharing.
 */
@Component({
  selector: 'kronos-report-access',
  imports: [MatButtonModule, MessageComponent],
  templateUrl: './report-access.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ReportAccessComponent {
  private readonly runs = inject(RunsService);
  private readonly confirmation = inject(ConfirmationService);
  private readonly session = inject(SessionService).current();

  readonly run = input.required<RunSummary>();
  /** The run after its visibility was changed. */
  readonly changed = output<RunProgress>();
  readonly deleted = output();

  protected readonly severalPeople = computed(() => this.session()?.mode === 'IAP');
  protected readonly admin = computed(() => this.session()?.admin === true);
  private readonly call = new PortalCall();
  protected readonly busy = this.call.busy;
  protected readonly error = this.call.error;

  protected toggle(): void {
    const { runId, visibility } = this.run();
    this.call.send(
      this.runs.setVisibility(runId, visibility === 'SHARED' ? 'PRIVATE' : 'SHARED'),
      (progress) => this.changed.emit(progress),
    );
  }

  protected remove(): void {
    const run = this.run();
    this.error.set(null);
    this.confirmation
      .ask({
        title: 'Delete this report?',
        text:
          'The report and all evidence of this run are deleted for everybody. This cannot be undone. The ' +
          'application and all other reports stay.',
        facts: [
          { label: 'Application ID', value: run.applicationId ?? 'Not known', strong: true },
          { label: 'Run ID', value: run.runId, strong: true },
        ],
        action: 'Delete the report',
        keep: 'Keep it',
      })
      .pipe(
        filter(Boolean),
        switchMap(() => this.runs.delete(run.runId)),
      )
      .subscribe({
        next: () => this.deleted.emit(),
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }
}

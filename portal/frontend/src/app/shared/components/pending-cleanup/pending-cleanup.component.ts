import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { filter, switchMap } from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { RunsService } from '../../../core/services/runs.service';
import { cleanupFacts } from '../../utils/cleanup';
import { ConfirmationService } from '../confirmation-dialog/confirmation.service';
import { GuideLinkComponent } from '../guide-link/guide-link.component';
import { MessageComponent } from '../message/message.component';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';
import { PendingCleanup, RunProgress } from '../../models/run.model';

/**
 * Test data of a finished run that is still in the application, and the one way to remove it: a confirmed click. Leaving
 * or closing the page never removes anything.
 */
@Component({
  selector: 'kronos-pending-cleanup',
  imports: [
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
    MessageComponent,
    StatusIndicatorComponent,
  ],
  templateUrl: './pending-cleanup.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PendingCleanupComponent {
  private readonly runs = inject(RunsService);
  private readonly confirmation = inject(ConfirmationService);

  readonly pending = input.required<PendingCleanup>();
  /** Only the state and the button, for tables. */
  readonly compact = input(false);
  /** After the worker was asked, with the new state of the run. */
  readonly requested = output<RunProgress>();

  protected readonly error = signal<ApiError | null>(null);
  protected readonly busy = signal(false);

  protected cleanUp(): void {
    const pending = this.pending();
    const again = pending.state === 'FAILED';
    this.error.set(null);
    this.confirmation
      .ask({
        title: again ? 'Try the cleanup again?' : 'Clean up this test data?',
        text:
          'Kronos asks your application to remove the test data of this run with its Cleanup API, at the address ' +
          'and with the settings the run was started with. The data is no longer available for investigation afterwards.',
        facts: cleanupFacts(pending),
        action: again ? 'Try again' : 'Clean up',
        keep: 'Keep the data',
      })
      .pipe(
        filter(Boolean),
        switchMap(() => {
          this.busy.set(true);
          return this.runs.cleanUp(pending.runId);
        }),
      )
      .subscribe({
        next: (progress) => {
          this.busy.set(false);
          this.requested.emit(progress);
        },
        error: (error: unknown) => {
          this.busy.set(false);
          this.error.set(toApiError(error));
        },
      });
  }
}

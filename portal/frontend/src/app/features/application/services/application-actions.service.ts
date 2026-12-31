import { computed, inject, Injectable } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { SessionService } from '~/core/services/session.service';
import { openMonitoring } from '~/shared/components/monitoring-dialog/monitoring-dialog.component';
import { ApplicationSummary } from '~/shared/models/application.model';
import { LARGE_DIALOG } from '~/shared/utils/dialogs';
import { chooseAction } from '../components/application-actions-dialog/application-actions-dialog.component';
import { ShareDialogComponent } from '../components/share-dialog/share-dialog.component';
import { SetupFlow } from './setup-flow.service';

/**
 * "Manage": what is done with a saved application less often, the same in the list and in its setup. Each page provides
 * its own, so that a failed question for the session is asked again.
 */
@Injectable()
export class ApplicationActions {
  private readonly dialog = inject(MatDialog);
  private readonly flow = inject(SetupFlow);
  private readonly session = inject(SessionService).current();

  /** Applications can be shared only in a shared Kronos. */
  readonly inCloud = computed(() => this.session()?.mode === 'IAP');
  /** Administrators of a shared Kronos see the applications of everybody, and approve their targets. */
  readonly administers = computed(() => this.inCloud() && this.session()?.admin === true);

  /**
   * The dialog is closed before another one opens.
   *
   * @param download what "Export" gives. The setup gives the text on the screen, also when it is not saved
   */
  manage(
    application: ApplicationSummary,
    download: () => void = () => this.flow.export(application),
  ): void {
    chooseAction(this.dialog, {
      application,
      administers: this.administers(),
      inCloud: this.inCloud(),
    }).subscribe((action) => {
      switch (action) {
        case 'share':
          return this.share(application);
        case 'monitor':
          return this.monitor(application);
        case 'duplicate':
          return this.flow.duplicate(application);
        case 'export':
          return download();
        case 'revokeTarget':
          return this.flow.revokeTarget(application);
        case 'delete':
          return this.flow.delete(application);
      }
    });
  }

  /** The monitoring of the Google Cloud resources, which official benchmarks need. Administrators approve there. */
  monitor(application: ApplicationSummary): void {
    openMonitoring(this.dialog, { application, administers: this.administers() }).subscribe(() =>
      this.flow.refresh(),
    );
  }

  /** Asks the backend who may run the application, and reads the list again afterwards. */
  private share(application: ApplicationSummary): void {
    this.dialog
      .open(ShareDialogComponent, { ...LARGE_DIALOG, data: application, width: '44rem' })
      .afterClosed()
      .subscribe(() => this.flow.refresh());
  }
}

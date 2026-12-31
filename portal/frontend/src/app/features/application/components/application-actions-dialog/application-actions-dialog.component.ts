import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { filter, Observable } from 'rxjs';
import { AppIdentityComponent } from '~/shared/components/app-identity/app-identity.component';
import { ApplicationSummary, sharingSummary } from '~/shared/models/application.model';
import { MonitoringStatus } from '~/shared/models/monitoring.model';
import { LARGE_DIALOG } from '~/shared/utils/dialogs';

export type ApplicationAction =
  'share' | 'monitor' | 'duplicate' | 'export' | 'revokeTarget' | 'delete';

export interface ApplicationActionsData {
  application: ApplicationSummary;
  /** Whether this is an administrator of a shared Kronos. */
  administers: boolean;
  /** Whether this Kronos is shared: only there applications can be shared. */
  inCloud: boolean;
}

/** Asks what to do with an application. Gives nothing when the dialog is closed without a choice. */
export function chooseAction(
  dialog: MatDialog,
  data: ApplicationActionsData,
): Observable<ApplicationAction> {
  return dialog
    .open<ApplicationActionsDialogComponent, ApplicationActionsData, ApplicationAction>(
      ApplicationActionsDialogComponent,
      { ...LARGE_DIALOG, data, width: '44rem' },
    )
    .afterClosed()
    .pipe(filter((action) => action !== undefined));
}

interface Entry {
  action: ApplicationAction;
  title: string;
  /** What it does, or how it is now. */
  text: string;
  button: string;
}

const MONITORING: Record<MonitoringStatus, string> = {
  NOT_SET_UP: 'Not set up. Official benchmarks of an application on Google Cloud need it.',
  WAITING: 'The project waits for the approval of an administrator.',
  APPROVED: 'The project is approved.',
};

/**
 * Everything that can be done with an application besides opening and running it. It only returns the choice: the page
 * carries it out, and asks before something is lost. What this person may not do is left out.
 */
@Component({
  selector: 'kronos-application-actions-dialog',
  imports: [AppIdentityComponent, MatButtonModule, MatDialogModule],
  templateUrl: './application-actions-dialog.component.html',
  styleUrl: './application-actions-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApplicationActionsDialogComponent {
  private readonly data = inject<ApplicationActionsData>(MAT_DIALOG_DATA);
  protected readonly application = this.data.application;
  protected readonly sections: { title: string; entries: Entry[] }[] = [
    { title: 'Access', entries: this.data.inCloud ? [this.sharing()] : [] },
    {
      title: 'Infrastructure',
      entries: this.application.monitoring ? [this.monitoring(this.application.monitoring)] : [],
    },
    {
      title: 'Configuration',
      entries: [
        {
          action: 'duplicate',
          title: 'Duplicate',
          text: 'Begins a new application with the same setup. Nothing is saved before you save it.',
          button: 'Duplicate',
        },
        {
          action: 'export',
          title: 'Export',
          text: 'Downloads the configuration as a JSON file, without the management key.',
          button: 'Export',
        },
      ],
    },
    {
      title: 'Administration',
      entries:
        this.data.administers && this.application.target.status === 'APPROVED'
          ? [
              {
                action: 'revokeTarget',
                title: 'Approved target',
                text: `Kronos may send load to ${this.application.target.origin}.`,
                button: 'Revoke the target approval',
              },
            ]
          : [],
    },
    {
      title: 'Delete',
      entries: [
        {
          action: 'delete',
          title: 'Delete the application',
          text: 'Removes its setup and its management key. Reports of earlier benchmarks stay.',
          button: 'Delete …',
        },
      ],
    },
  ].filter(({ entries }) => entries.length > 0) as { title: string; entries: Entry[] }[];

  private sharing(): Entry {
    return {
      action: 'share',
      title: 'Sharing',
      text: `${sharingSummary(this.application.sharing) ?? 'Shared with nobody'}.`,
      button: 'Share …',
    };
  }

  private monitoring(status: MonitoringStatus): Entry {
    return {
      action: 'monitor',
      title: 'Infrastructure monitoring',
      text: MONITORING[status],
      button: 'Open monitoring …',
    };
  }
}

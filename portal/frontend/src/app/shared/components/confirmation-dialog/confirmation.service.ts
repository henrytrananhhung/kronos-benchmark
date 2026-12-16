import { inject, Injectable } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { map, Observable } from 'rxjs';
import { Confirmation, ConfirmationDialogComponent } from './confirmation-dialog.component';

/** Asks before something is lost. */
@Injectable({ providedIn: 'root' })
export class ConfirmationService {
  private readonly dialog = inject(MatDialog);

  ask(confirmation: Confirmation): Observable<boolean> {
    return this.dialog
      .open<ConfirmationDialogComponent, Confirmation, boolean>(ConfirmationDialogComponent, {
        data: confirmation,
        maxWidth: '32rem',
      })
      .afterClosed()
      .pipe(map((confirmed) => confirmed === true));
  }
}

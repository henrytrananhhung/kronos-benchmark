import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';

export interface Confirmation {
  title: string;
  text: string;
  /** Text of the button that does it. */
  action: string;
  /** Text of the button that changes nothing. */
  keep: string;
}

/** Closes with true when the user confirms. */
@Component({
  selector: 'kronos-confirmation-dialog',
  imports: [MatButtonModule, MatDialogModule],
  templateUrl: './confirmation-dialog.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConfirmationDialogComponent {
  protected readonly data = inject<Confirmation>(MAT_DIALOG_DATA);
}

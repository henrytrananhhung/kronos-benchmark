import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';

/** A labelled value in a confirmation, for example the application ID. */
export interface ConfirmationFact {
  label: string;
  value: string;
  /** Shown in bold, for what matters most. */
  strong?: boolean;
}

export interface Confirmation {
  title: string;
  text: string;
  /** Labelled values that say exactly what is affected. */
  facts?: ConfirmationFact[];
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
  styleUrl: './confirmation-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConfirmationDialogComponent {
  protected readonly data = inject<Confirmation>(MAT_DIALOG_DATA);
}

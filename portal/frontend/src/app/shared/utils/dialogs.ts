import { MatDialogConfig } from '@angular/material/dialog';

/**
 * For dialogs with a lot in them. They use the size of the window, and only their content scrolls: the title and the
 * actions stay visible. The focus starts at the title, so that nothing is skipped.
 */
export const LARGE_DIALOG: MatDialogConfig = {
  maxWidth: '95vw',
  maxHeight: '92vh',
  panelClass: 'large-dialog',
  autoFocus: 'first-heading',
};

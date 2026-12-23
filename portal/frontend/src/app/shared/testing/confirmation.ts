import { Provider } from '@angular/core';
import { of } from 'rxjs';
import { Confirmation } from '../components/confirmation-dialog/confirmation-dialog.component';
import { ConfirmationService } from '../components/confirmation-dialog/confirmation.service';

/** Answers every question of a test without a dialog, and keeps what was asked. */
export function provideConfirmation(answer: () => boolean, asked: Confirmation[] = []): Provider {
  return {
    provide: ConfirmationService,
    useValue: {
      ask: (confirmation: Confirmation) => {
        asked.push(confirmation);
        return of(answer());
      },
    },
  };
}

import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import {
  AccessChangeRequest,
  AccessChangeResult,
  OutcomeKind,
  Refusal,
} from '~/features/admin/models/admin.model';

/** What happened to each address of a change, in words. */
const OUTCOMES: Record<OutcomeKind, string> = {
  ADDED: 'Added. IAP can take 2 to 7 minutes or more before the person can open Kronos',
  ALREADY_PRESENT: 'Already a participant; nothing changed',
  REMOVED: 'Removed',
  NOT_PRESENT: 'Was no participant; nothing changed',
  IS_ADMIN: 'Administrator: set in the deployment configuration, never here',
  OUTSIDE_KRONOS: 'Has entry through a grant that Kronos does not change, such as a condition',
  DOMAIN_NOT_ALLOWED: 'Not in a domain allowed for participants',
  REFUSED: 'Refused by Google Cloud',
};

const REFUSALS: Record<Refusal, string> = {
  EXPIRED:
    'Not applied: the monitor read the request more than ten minutes after it was made. Ask again.',
  NOT_ADMIN: 'Not applied: the person who asked is no administrator of this deployment.',
  CHANGES_DISABLED: 'Not applied: this deployment only lists participants.',
  PARTICIPANTS_IN_ACCESS_FILE:
    'Not applied: participants still come from access.json until the deployment switches to the IAP policy.',
  INVALID: 'Not applied: the request could not be read.',
};

/** Changes of participants that wait for the monitor, and the last answers. */
@Component({
  selector: 'kronos-change-outcomes',
  imports: [DatePipe],
  templateUrl: './change-outcomes.component.html',
  styleUrl: './change-outcomes.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChangeOutcomesComponent {
  readonly pending = input.required<AccessChangeRequest[]>();
  readonly recent = input.required<AccessChangeResult[]>();

  protected outcome(kind: OutcomeKind): string {
    return OUTCOMES[kind];
  }

  protected refusalText(refusal: Refusal): string {
    return REFUSALS[refusal];
  }

  protected failed(kind: OutcomeKind): boolean {
    return kind === 'REFUSED' || kind === 'DOMAIN_NOT_ALLOWED' || kind === 'IS_ADMIN';
  }
}

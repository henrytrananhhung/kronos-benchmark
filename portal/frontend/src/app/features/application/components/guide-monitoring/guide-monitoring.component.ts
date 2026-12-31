import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MISSING_REASONS, MissingReason } from '~/shared/models/monitoring.model';

const ACTIONS: Record<MissingReason, string> = {
  NOT_YET_VISIBLE: 'Wait. Kronos asks again by itself.',
  NO_PERMISSION: 'Run the commands of step 4 in the dialog, then “Collect again”.',
  NOT_FOUND:
    'Correct the name, the region or the project in the dialog. It counts for the next run.',
  NO_DATA:
    'Often normal: nothing used the resource in this minute, or the load was shorter than a minute.',
  API_DISABLED: 'Enable the Google API of this service in your project, then “Collect again”.',
  ERROR: 'Try “Collect again” later.',
};

/** Section "Infrastructure monitoring" of the Integration Guide: only what Kronos really does. */
@Component({
  selector: 'kronos-guide-monitoring',
  imports: [RouterLink],
  templateUrl: './guide-monitoring.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideMonitoringComponent {
  protected readonly missing = Object.entries(MISSING_REASONS).map(([reason, text]) => ({
    text,
    action: ACTIONS[reason as MissingReason],
  }));
}

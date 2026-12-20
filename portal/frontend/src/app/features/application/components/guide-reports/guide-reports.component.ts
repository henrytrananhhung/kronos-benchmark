import { ChangeDetectionStrategy, Component } from '@angular/core';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';

/** Section "Understanding reports" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-reports',
  imports: [StatusIndicatorComponent],
  templateUrl: './guide-reports.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideReportsComponent {
  protected readonly verdicts = [
    {
      status: 'PASS',
      means: 'No business rule was broken, and all evidence of what was stored is there.',
      action:
        'Look at the errors and answer times under “Requests and performance”: they are shown, not judged.',
    },
    {
      status: 'FAIL',
      means: 'Your application broke at least one business rule, and there is proof for it.',
      action: 'Read “What went wrong”. It names users, spaces or amounts.',
    },
    {
      status: 'INCOMPLETE',
      means:
        'Evidence is missing, so Kronos cannot judge. This is neither a pass nor a proven failure of your application.',
      action: 'Look for the missing part: often an Audit that did not finish, or a cancelled run.',
    },
    {
      status: 'INVALID',
      means:
        'Kronos did not deliver the agreed load. That is a failure of the measurement, not of your application.',
      action:
        'Repeat it with more virtual users, or on a computer with more free memory and processor time.',
    },
  ];
}

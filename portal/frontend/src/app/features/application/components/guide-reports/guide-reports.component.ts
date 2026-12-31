import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';

/** Section "Understanding reports" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-reports',
  imports: [RouterLink, StatusIndicatorComponent],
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
        'The evidence of the load is missing or unreliable: operations are missing that Kronos cannot account for, a race did not get all its users, or something outside the test, such as another user of the spaces, interfered. It is not a failure of your application, and the cause is not yet known.',
      action:
        'Read “Needs attention” and the load generator. Then repeat it, for example with more virtual users, or on a computer with more free memory and processor time.',
    },
  ];
}

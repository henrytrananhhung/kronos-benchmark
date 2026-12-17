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
      means: 'No rule was broken, and all evidence is there.',
      action: 'Nothing. Look at the response times if you want to improve them.',
    },
    {
      status: 'FAIL',
      means: 'At least one rule was broken, and there is proof for it.',
      action: 'Read “What went wrong”. It names users, spaces or amounts.',
    },
    {
      status: 'INCOMPLETE',
      means: 'No broken rule was proven, but evidence is missing. This is not a pass.',
      action: 'Look for the missing part: often an Audit that did not finish, or a cancelled run.',
    },
    {
      status: 'INVALID',
      means: 'Kronos did not send the agreed load, so the run says nothing about your application.',
      action:
        'Repeat it with more virtual users, or on a computer with more free memory and processor time.',
    },
  ];
}

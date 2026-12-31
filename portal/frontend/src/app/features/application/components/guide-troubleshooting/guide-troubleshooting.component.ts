import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageComponent } from '~/shared/components/message/message.component';
import { guideTitle } from '~/shared/utils/guide-sections';
import { PLACES, PROBLEMS, STATUSES } from '~/features/application/utils/troubleshooting';

/** Section "Troubleshooting" of the Integration Guide, with the real messages of the worker. */
@Component({
  selector: 'kronos-guide-troubleshooting',
  imports: [MessageComponent, RouterLink],
  templateUrl: './guide-troubleshooting.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideTroubleshootingComponent {
  protected readonly places = PLACES;
  protected readonly statuses = STATUSES;
  protected readonly groups = PROBLEMS;
  protected readonly titleOf = guideTitle;
}

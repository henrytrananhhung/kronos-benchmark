import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { WorkloadsService } from '~/core/services/workloads.service';

/** Section "Integration trial" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-trial',
  templateUrl: './guide-trial.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideTrialComponent {
  protected readonly settings = inject(WorkloadsService).current();
}

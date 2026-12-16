import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { RouterLink } from '@angular/router';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { trialStatement } from '../../utils/statements';
import { StepBarComponent } from '../step-bar/step-bar.component';

/** Step 5: what a trial does, and how the last one ended. It is started on the page "Run Benchmark". */
@Component({
  selector: 'kronos-trial-section',
  imports: [
    DatePipe,
    MatButtonModule,
    MatCardModule,
    MessageComponent,
    RouterLink,
    StatusIndicatorComponent,
    StepBarComponent,
  ],
  templateUrl: './trial-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class TrialSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  protected readonly trial = computed(() => trialStatement(this.store.summary()?.lastRuns ?? []));
  /** What has to happen before a trial can start, or null. */
  protected readonly obstacle = computed(() => {
    const summary = this.store.summary();
    if (!summary || this.store.dirty()) {
      return 'Save your changes first.';
    }
    if (!summary.valid) {
      return 'The setup is not complete yet. Step 4 shows what is open.';
    }
    return summary.keySaved ? null : 'Enter the management key in step 1 first.';
  });
}

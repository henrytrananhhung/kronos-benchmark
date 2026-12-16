import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { OPERATIONS } from '../../utils/kronos-values';
import { withKey } from '../../utils/setup';
import { DataFlowComponent } from '../data-flow/data-flow.component';
import { OpenPointsComponent } from '../open-points/open-points.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

/** Step 4: everything at a glance. What is open, the way of the data, and all requests. */
@Component({
  selector: 'kronos-review-section',
  imports: [
    DataFlowComponent,
    MatCardModule,
    MatExpansionModule,
    MessageComponent,
    OpenPointsComponent,
    RequestPreviewComponent,
    StepBarComponent,
  ],
  templateUrl: './review-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class ReviewSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  protected readonly points = computed(() =>
    withKey(this.store.openPoints(), this.store.keySaved()),
  );
  /** Without recommendations, which do not prevent a benchmark. */
  protected readonly open = computed(
    () => this.points().filter(({ kind }) => kind !== 'hint').length,
  );
  protected readonly requests = computed(() => {
    const preview = this.store.preview();
    const illustrative = this.store.illustrative();
    return [
      { title: 'Seed', request: preview?.management.seed, illustrative: false },
      ...OPERATIONS.map(({ name, label }) => ({
        title: label,
        request: preview?.operations[name],
        illustrative,
      })),
      { title: 'Audit', request: preview?.management.audit, illustrative: false },
      { title: 'Cleanup', request: preview?.management.cleanup, illustrative: false },
    ];
  });
  protected readonly built = computed(
    () => this.requests().filter(({ request }) => request && !request.problem).length,
  );
}

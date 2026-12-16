import { ChangeDetectionStrategy, Component, computed, inject, output } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { IssueListComponent } from '../../../../shared/components/issue-list/issue-list.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ValidationIssue } from '../../../../shared/models/validation-issue.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { OPERATIONS } from '../../utils/kronos-values';
import { DataFlowComponent } from '../data-flow/data-flow.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';

/** Everything at a glance before saving: findings, the way of the data, and all requests. */
@Component({
  selector: 'kronos-review-section',
  imports: [
    DataFlowComponent,
    IssueListComponent,
    MatCardModule,
    MessageComponent,
    RequestPreviewComponent,
  ],
  templateUrl: './review-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReviewSectionComponent {
  protected readonly store = inject(ConfigurationStore);

  readonly issueSelected = output<ValidationIssue>();

  protected readonly requests = computed(() => {
    const preview = this.store.preview();
    return [
      { title: 'Seed', request: preview?.management.seed },
      ...OPERATIONS.map(({ name, label }) => ({
        title: label,
        request: preview?.operations[name],
      })),
      { title: 'Audit', request: preview?.management.audit },
      { title: 'Cleanup', request: preview?.management.cleanup },
    ];
  });
}

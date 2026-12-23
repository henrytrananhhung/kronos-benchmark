import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ApiError } from '~/core/services/api-error';
import { IssueListComponent } from '../issue-list/issue-list.component';
import { MessageComponent } from '../message/message.component';

/** Why a call to the portal failed, with the findings of the backend. What the person can do about it goes inside. */
@Component({
  selector: 'kronos-problem',
  imports: [IssueListComponent, MessageComponent],
  templateUrl: './problem.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ProblemComponent {
  readonly problem = input.required<ApiError>();
}

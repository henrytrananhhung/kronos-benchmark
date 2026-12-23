import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ValidationIssue } from '~/shared/models/validation-issue.model';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';

/** Findings of the backend with the place and what to do about them. */
@Component({
  selector: 'kronos-issue-list',
  imports: [StatusIndicatorComponent],
  templateUrl: './issue-list.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class IssueListComponent {
  readonly issues = input.required<ValidationIssue[]>();
  /** Shows the places as buttons. */
  readonly selectable = input(false);
  readonly selected = output<ValidationIssue>();
}

import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ExecutionResult } from '~/shared/models/result.model';
import { unverifiedRequirements } from '~/features/reports/utils/requirement-groups';

/** What the project asks for and this run says nothing about, so that a pass claims no more than it proves. */
@Component({
  selector: 'kronos-unverified-requirements',
  templateUrl: './unverified-requirements.component.html',
  styleUrl: '../../styles/report.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class UnverifiedRequirementsComponent {
  readonly executions = input.required<ExecutionResult[]>();

  protected readonly rows = computed(() => unverifiedRequirements(this.executions()));
}

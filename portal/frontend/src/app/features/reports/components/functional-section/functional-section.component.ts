import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { ExecutionResult } from '~/shared/models/result.model';
import { isVerified } from '~/features/reports/utils/requirement-groups';
import { RequirementListComponent } from '../requirement-list/requirement-list.component';

/** What decides the verdict of one workload: the business rules, and whether the evidence for them is complete. */
@Component({
  selector: 'kronos-functional-section',
  imports: [RequirementListComponent, StatusIndicatorComponent],
  templateUrl: './functional-section.component.html',
  styleUrl: '../../styles/report.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class FunctionalSectionComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Whether it says what the sections show. Once is enough in a report with several workloads. */
  readonly explained = input(true);

  /** Without it, the run ended before its verification. */
  protected readonly verified = computed(() => isVerified(this.execution()));
}

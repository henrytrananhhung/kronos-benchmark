import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { WorkloadPreview } from '../../../../shared/models/workload.model';

/** The executions exactly as the worker will plan them. Every number comes from the backend. */
@Component({
  selector: 'kronos-workload-plan',
  imports: [DecimalPipe],
  templateUrl: './workload-plan.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkloadPlanComponent {
  readonly preview = input<WorkloadPreview | null>(null);
  /** Why the backend refuses these settings. */
  readonly problem = input<string | null>(null);

  /** "sustained-1: 1,999 reads, sustained-2: 1,999 reads", numbers from the backend. */
  protected readonly warmUp = computed(() =>
    (this.preview()?.executions ?? [])
      .map(({ id, warmUpOperations }) => `${id}: ${warmUpOperations.toLocaleString('en-US')} reads`)
      .join(', '),
  );
}

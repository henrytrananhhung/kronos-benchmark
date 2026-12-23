import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MIX_INITIALS, operationsIn } from '~/shared/models/operations';
import { WorkloadPreview } from '~/shared/models/workload.model';
import { MixPipe } from '~/shared/pipes/mix.pipe';
import { decimal } from '~/shared/utils/numbers';

/** The executions exactly as the worker will plan them. Every number comes from the backend. */
@Component({
  selector: 'kronos-workload-plan',
  imports: [DecimalPipe, MixPipe],
  templateUrl: './workload-plan.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkloadPlanComponent {
  readonly preview = input<WorkloadPreview | null>(null);
  /** Why the backend refuses these settings. */
  readonly problem = input<string | null>(null);

  protected readonly initials = MIX_INITIALS;
  protected readonly operationsIn = operationsIn;
  /** One column for each operation that the backend plans with. */
  protected readonly headings = computed(() =>
    operationsIn(this.preview()?.planned ?? {}).map(
      ({ counted }) => counted[0].toUpperCase() + counted.slice(1),
    ),
  );

  /** "sustained-1: 1,999 reads, sustained-2: 1,999 reads", numbers from the backend. */
  protected readonly warmUp = computed(() =>
    (this.preview()?.executions ?? [])
      .map(({ id, warmUpOperations }) => `${id}: ${decimal(warmUpOperations)} reads`)
      .join(', '),
  );
}

import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ExecutionResult } from '~/shared/models/result.model';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { deliveryOf, warnedShortfall } from '~/features/reports/utils/delivery-share';
import {
  endedLabel,
  isRace,
  lateResponses,
  loadRows,
  lowestDelivery,
} from '~/features/reports/utils/execution-figures';
import { RequirementListComponent } from '../requirement-list/requirement-list.component';
import { TimeChartComponent } from '../time-chart/time-chart.component';

/** How much of the planned load Kronos sent in one workload, and what came back. Reported, not judged. */
@Component({
  selector: 'kronos-delivery-section',
  imports: [MeasuredPipe, RequirementListComponent, TimeChartComponent],
  templateUrl: './delivery-section.component.html',
  styleUrl: '../../styles/report.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class DeliverySectionComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Whether it says what the section shows. Once is enough in a report with several workloads. */
  readonly explained = input(true);

  protected readonly race = computed(() => isRace(this.execution().workload));
  protected readonly series = computed(() => this.execution().metrics?.series ?? []);
  protected readonly delivery = computed(() => deliveryOf(this.execution().metrics));
  protected readonly shortfall = computed(() => warnedShortfall(this.execution()) !== null);
  protected readonly rows = computed(() => loadRows(this.execution()));
  protected readonly late = computed(() => lateResponses(this.execution()));
  protected readonly noAnswer = computed(
    () => this.execution().metrics?.total.outcomes.UNKNOWN ?? 0,
  );
  /** Where the load fell behind most. With everything sent, a weak second is only the jitter of single requests. */
  protected readonly lowest = computed(() =>
    this.race() || !this.delivery()?.missing ? null : lowestDelivery(this.series()),
  );
  /** The rest of the planned load in percent. Both shares add up to 100%, and one missing request is never 0%. */
  protected readonly missingShare = computed(() => {
    const share = this.delivery()?.share ?? null;
    return share === null ? null : 100 - share;
  });
  protected readonly loadSeconds = computed(
    () => this.execution().workload.durationSeconds ?? this.series().length,
  );
  /** Plan and reality on one chart: the plan is dashed. */
  protected readonly throughput = computed(() => [
    { label: 'Planned', values: this.series().map(({ scheduled }) => scheduled), target: true },
    { label: 'Sent', values: this.series().map(({ submitted }) => submitted) },
    {
      label: endedLabel(this.execution().metrics),
      values: this.series().map(({ completed }) => completed),
    },
  ]);
}

import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { OPERATIONS } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { originOf, seedField, valueLabel } from '~/features/application/utils/kronos-values';
import { OriginChipComponent } from '../origin-chip/origin-chip.component';

/** The way of every value: from the seed answer through Kronos into the business requests. */
@Component({
  selector: 'kronos-data-flow',
  imports: [OriginChipComponent],
  templateUrl: './data-flow.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class DataFlowComponent {
  private readonly store = inject(ConfigurationStore);

  protected readonly flows = computed(() => {
    const usages = this.store.usages();
    const variables = OPERATIONS.flatMap(({ name }) => this.store.variables(name));
    return [...new Set(usages.map((usage) => usage.variable))]
      .map((variable) => ({
        variable,
        origin: originOf(variable),
        label: valueLabel(variable),
        field: seedField(variable, this.store.mapping()),
        sample: variables.find(({ name }) => name === variable)?.sample,
        uses: usages
          .filter((usage) => usage.variable === variable)
          .map((usage) => ({
            operation: OPERATIONS.find(({ name }) => name === usage.operation)!.label,
            place: usage.place,
          })),
      }))
      .sort((a, b) => b.origin.localeCompare(a.origin));
  });
}

import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ExecutionResult, Workload } from '~/shared/models/result.model';
import { whole } from '~/shared/utils/numbers';
import { isRace, mixInWords, mixOf } from '~/features/reports/utils/execution-figures';

interface Setting {
  label: string;
  value: string;
}

/**
 * What the benchmark was told to do, apart from what it measured. The configured rate is a parameter of the load, not a
 * capacity that the application must reach.
 */
@Component({
  selector: 'kronos-benchmark-configuration',
  templateUrl: './benchmark-configuration.component.html',
  styleUrls: ['../../styles/report.scss', './benchmark-configuration.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class BenchmarkConfigurationComponent {
  readonly executions = input.required<ExecutionResult[]>();

  /** One row for each different configuration, with the workloads that had it. */
  protected readonly rows = computed(() => {
    const rows: { workloads: string[]; settings: Setting[] }[] = [];
    for (const { workload } of this.executions()) {
      const settings = settingsOf(workload);
      const same = rows.find((row) => JSON.stringify(row.settings) === JSON.stringify(settings));
      if (same) {
        same.workloads.push(workload.id);
      } else {
        rows.push({ workloads: [workload.id], settings });
      }
    }
    return rows;
  });
  protected readonly several = computed(() => this.executions().length > 1);
}

/** A race has no rate and no duration: all its users start together. */
function settingsOf(workload: Workload): Setting[] {
  const mix = mixOf(workload);
  const load = isRace(workload)
    ? [{ label: 'Start', value: 'All users at the same time' }]
    : [
        { label: 'Request rate', value: measured(workload.ratePerSecond, ' req/s') },
        { label: 'Duration', value: measured(workload.durationSeconds, ' s') },
      ];
  return [
    ...load,
    { label: 'Users', value: measured(workload.users) },
    { label: 'Parking spaces', value: measured(workload.spaces) },
    {
      label: 'Workload mix',
      value: `${mixInWords(mix.value)}${mix.recorded ? '' : ' (not recorded in this older result; it was the only mix at that time)'}`,
    },
  ];
}

function measured(value: number | undefined, unit = ''): string {
  return value === undefined ? 'Not recorded' : whole(value) + unit;
}

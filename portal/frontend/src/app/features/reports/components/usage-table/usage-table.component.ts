import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** What was measured of one value, in words. Null: there is no such value for this row, which is not the same as missing. */
export interface UsageRow {
  id: string;
  label: string;
  average: string | null;
  highest: string | null;
  /** The highest p99 of a sample, estimated from groups of values. */
  p99?: string | null;
  configured: string | null;
  /** Why nothing was measured. It stands instead of the values. */
  missing?: string | null;
}

/**
 * How much of its capacity something used: average, highest sample, estimated p99 and the configured value beside each
 * other, because each of them alone is easily misread. Nothing here says whether a value is good or bad.
 */
@Component({
  selector: 'kronos-usage-table',
  templateUrl: './usage-table.component.html',
  styleUrls: ['../../styles/report.scss', './usage-table.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block overflow-x-auto' },
})
export class UsageTableComponent {
  /** What the table describes, for screen readers. */
  readonly caption = input.required<string>();
  readonly rows = input.required<UsageRow[]>();
  /** What the average covers. */
  readonly average = input('Avg (full minutes)');
  /** How long one sample is. */
  readonly highest = input('Max 1-min sample');

  /** Only some measurements have percentiles. Without any, the column would only hold empty cells. */
  protected readonly withP99 = computed(() => this.rows().some(({ p99 }) => !!p99));
}

import { formatDate } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  LOCALE_ID,
  model,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RunSummary } from '~/shared/models/run.model';
import {
  CATEGORIES,
  isFiltered,
  lastMinute,
  NO_FILTERS,
  Period,
  PERIODS,
  rangeOf,
  RunFilters,
  VERDICTS,
  WORKLOADS,
} from '~/features/reports/utils/run-filters';

/** Which runs the list shows: every filter narrows it further. */
@Component({
  selector: 'kronos-report-filters',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  templateUrl: './report-filters.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportFiltersComponent {
  /** All runs that the person may see, for the names of their applications. */
  readonly runs = input.required<RunSummary[]>();
  readonly filters = model.required<RunFilters>();

  protected readonly periods = PERIODS;
  protected readonly categories = CATEGORIES;
  protected readonly workloads = WORKLOADS;
  protected readonly verdicts = VERDICTS;

  /** By name, with the ID where several have the same one. A chosen application stays, also without any run left. */
  protected readonly applications = computed(() => {
    const names = new Map<string, string>();
    for (const { applicationId, applicationName } of this.runs()) {
      if (applicationId && !names.has(applicationId)) {
        names.set(applicationId, applicationName ?? applicationId);
      }
    }
    const chosen = this.filters().applicationId;
    if (chosen && !names.has(chosen)) {
      names.set(chosen, chosen);
    }
    const all = [...names.values()];
    return [...names]
      .map(([id, name]) => ({
        id,
        label: all.filter((other) => other === name).length > 1 ? `${name} (${id})` : name,
      }))
      .sort((a, b) => a.label.localeCompare(b.label));
  });
  protected readonly active = computed(() => isFiltered(this.filters()));

  private readonly locale = inject(LOCALE_ID);

  protected change(changes: Partial<RunFilters>): void {
    this.filters.set({ ...this.filters(), ...changes });
  }

  /** A custom range begins with the days that were chosen before, or with today, so that both ends are complete. */
  protected choosePeriod(period: Period): void {
    if (period !== 'CUSTOM') {
      this.change({ period, from: '', to: '' });
      return;
    }
    const before = this.filters();
    const range = rangeOf(
      before.period === 'ALL' ? { ...before, period: 'TODAY' } : before,
      new Date(),
    );
    this.change({ period, from: this.minute(range.from), to: this.minute(lastMinute(range)) });
  }

  /** A date that is only half typed changes nothing yet. */
  protected typed(end: 'from' | 'to', { value, validity }: HTMLInputElement): void {
    if (!validity.badInput) {
      this.change({ [end]: value });
    }
  }

  protected reset(): void {
    this.filters.set(NO_FILTERS);
  }

  /** In the form that a field for date and time uses, in the time zone of the browser. */
  private minute(date: Date | null): string {
    return date ? formatDate(date, "yyyy-MM-dd'T'HH:mm", this.locale) : '';
  }
}

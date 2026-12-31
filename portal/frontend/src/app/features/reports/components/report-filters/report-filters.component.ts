import { formatDate } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  LOCALE_ID,
  model,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RunSummary } from '~/shared/models/run.model';
import {
  CATEGORIES,
  customRange,
  isFiltered,
  lastMinute,
  NO_FILTERS,
  Period,
  PERIODS,
  RunFilters,
  TimeRange,
  VERDICTS,
  WORKLOADS,
} from '~/features/reports/utils/run-filters';

type End = 'from' | 'to';

/** One end of a typed range. Without a time, it is the whole day. */
interface Moment {
  date: string;
  time: string;
}

function momentOf(text: string): Moment {
  const [date, time = ''] = text.split('T');
  return { date, time };
}

function textOf({ date, time }: Moment): string {
  return time ? `${date}T${time}` : date;
}

/** Which runs the list shows: every filter narrows it further. */
@Component({
  selector: 'kronos-report-filters',
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
  ],
  templateUrl: './report-filters.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportFiltersComponent {
  /** All runs that the person may see, for the names of their applications. */
  readonly runs = input.required<RunSummary[]>();
  readonly filters = model.required<RunFilters>();
  /** What the period of the filters means now. */
  readonly range = input.required<TimeRange>();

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
  /** The first and the last day in the two fields, also of a period that was chosen with one click. */
  protected readonly ends = computed((): Record<End, Moment> => {
    const { period, from, to } = this.filters();
    const range = this.range();
    return period === 'CUSTOM'
      ? { from: momentOf(from), to: momentOf(to) }
      : { from: momentOf(this.day(range.from)), to: momentOf(this.day(lastMinute(range))) };
  });
  /** How many filters under "More filters" narrow the list. */
  protected readonly more = computed(() => {
    const { applicationId, workload } = this.filters();
    return [applicationId, workload, this.ends().from.time, this.ends().to.time].filter(Boolean)
      .length;
  });
  /** Open when a filter in it counts, for example after a reload. It can be closed again. */
  protected readonly open = linkedSignal<boolean, boolean>({
    source: () => this.more() > 0,
    computation: (counts, previous) => counts || (previous?.value ?? false),
  });
  protected readonly active = computed(() => isFiltered(this.filters()));

  private readonly locale = inject(LOCALE_ID);

  protected change(changes: Partial<RunFilters>): void {
    this.filters.set({ ...this.filters(), ...changes });
  }

  protected choosePeriod(period: Period): void {
    this.change({ period, from: '', to: '' });
  }

  /** A date or a time that is only half typed changes nothing yet. A time belongs to its date. */
  protected enter(end: End, part: 'date' | 'time', { value, validity }: HTMLInputElement): void {
    if (validity.badInput) {
      return;
    }
    const { from, to } = this.ends();
    const moment: Moment = { ...this.ends()[end], [part]: value };
    const typed = moment.date && textOf(moment);
    this.change(end === 'from' ? customRange(typed, textOf(to)) : customRange(textOf(from), typed));
  }

  protected reset(): void {
    this.filters.set(NO_FILTERS);
  }

  private day(date: Date | null): string {
    return date ? formatDate(date, 'yyyy-MM-dd', this.locale) : '';
  }
}

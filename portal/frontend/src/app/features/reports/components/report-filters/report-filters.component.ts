import { formatDate } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  LOCALE_ID,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerInputEvent, MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RunSummary } from '~/shared/models/run.model';
import { ReportFilters } from '~/features/reports/services/report-filters';
import { provideDayFirstDates } from '~/features/reports/utils/day-first-date-adapter';
import {
  CATEGORIES,
  customRange,
  isFiltered,
  lastMinute,
  NO_FILTERS,
  RunFilters,
  TimeRange,
  VERDICTS,
  WORKLOADS,
} from '~/features/reports/utils/run-filters';
import { OwnerFilterComponent } from '../owner-filter/owner-filter.component';
import { PeriodShortcutsComponent } from '../period-shortcuts/period-shortcuts.component';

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

function dateOf(day: string): Date | null {
  return day ? new Date(`${day}T00:00`) : null;
}

/** Which runs the list shows: every filter narrows it further. */
@Component({
  selector: 'kronos-report-filters',
  imports: [
    MatButtonModule,
    MatDatepickerModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    OwnerFilterComponent,
  ],
  providers: provideDayFirstDates(),
  templateUrl: './report-filters.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportFiltersComponent {
  /** All runs that the person may see, for the names of their applications and owners. */
  readonly runs = input.required<RunSummary[]>();
  /** Whether several people use this Kronos. Otherwise every run has the same owner. */
  readonly severalPeople = input(false);
  /** What the period of the filters means now. */
  readonly range = input.required<TimeRange>();

  protected readonly filters = inject(ReportFilters).current;
  protected readonly shortcuts = PeriodShortcutsComponent;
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
  /** What narrows the list is always visible, also before the portal has said whether several people use it. */
  protected readonly withOwner = computed(() => this.severalPeople() || !!this.filters().owner);
  /** The first and the last day in the two fields, also of a period that was chosen with one click. */
  protected readonly ends = computed((): Record<End, Moment> => {
    const { period, from, to } = this.filters();
    const range = this.range();
    return period === 'CUSTOM'
      ? { from: momentOf(from), to: momentOf(to) }
      : { from: momentOf(this.day(range.from)), to: momentOf(this.day(lastMinute(range))) };
  });
  // Dates of their own, which stay the same object while the day does: the picker writes a new one into its field, over
  // what somebody is typing there. The page reads the runs again every few seconds.
  private readonly fromDay = computed(() => this.ends().from.date);
  private readonly toDay = computed(() => this.ends().to.date);
  protected readonly fromDate = computed(() => dateOf(this.fromDay()));
  protected readonly toDate = computed(() => dateOf(this.toDay()));
  /** What was typed as a date and is none. The filter before it stays. */
  protected readonly noDate = signal('');
  /** How many filters under "More filters" narrow the list. */
  protected readonly more = computed(() => {
    const { applicationId, owner, workload } = this.filters();
    const { from, to } = this.ends();
    return [applicationId, owner, workload, from.time, to.time].filter(Boolean).length;
  });
  /** Open when a filter in it counts, for example after a reload. It can be closed again. */
  protected readonly open = linkedSignal<boolean, boolean>({
    source: () => this.more() > 0,
    computation: (counts, previous) => counts || (previous?.value ?? false),
  });
  protected readonly active = computed(() => isFiltered(this.filters()));

  private readonly locale = inject(LOCALE_ID);

  protected change(changes: Partial<RunFilters>): void {
    this.noDate.set('');
    this.filters.set({ ...this.filters(), ...changes });
  }

  /** A day that was typed to its end or chosen in the calendar. */
  protected enterDate(
    end: End,
    { target, targetElement, value }: MatDatepickerInputEvent<Date>,
  ): void {
    const typed = (targetElement as HTMLInputElement).value.trim();
    if (!value && typed) {
      target.value = end === 'from' ? this.fromDate() : this.toDate();
      this.noDate.set(typed);
      return;
    }
    const date = this.day(value);
    if (date === this.ends()[end].date) {
      this.noDate.set('');
    } else {
      this.enter(end, { date });
    }
  }

  /** A time that is only half typed changes nothing yet. */
  protected enterTime(end: End, { value, validity }: HTMLInputElement): void {
    if (!validity.badInput) {
      this.enter(end, { time: value });
    }
  }

  /** A time belongs to its date, and goes with it. */
  private enter(end: End, part: Partial<Moment>): void {
    const { from, to } = this.ends();
    const moment: Moment = { ...this.ends()[end], ...part };
    const text = moment.date && textOf(moment);
    this.change(end === 'from' ? customRange(text, textOf(to)) : customRange(textOf(from), text));
  }

  protected reset(): void {
    this.change(NO_FILTERS);
  }

  private day(date: Date | null): string {
    return date ? formatDate(date, 'yyyy-MM-dd', this.locale) : '';
  }
}

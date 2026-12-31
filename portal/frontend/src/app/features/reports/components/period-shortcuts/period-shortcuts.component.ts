import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCalendarHeader, MatDateRangePicker } from '@angular/material/datepicker';
import { ReportFilters } from '~/features/reports/services/report-filters';
import { Period, PERIODS } from '~/features/reports/utils/run-filters';

/** The top of the calendar: periods with one click, then the month as usual. The date picker creates it. */
@Component({
  selector: 'kronos-period-shortcuts',
  imports: [MatButtonModule, MatCalendarHeader],
  templateUrl: './period-shortcuts.component.html',
  styleUrl: './period-shortcuts.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PeriodShortcutsComponent {
  private readonly picker = inject<MatDateRangePicker<Date>>(MatDateRangePicker);

  protected readonly filters = inject(ReportFilters).current;
  protected readonly periods = PERIODS;

  protected choose(period: Period): void {
    this.filters.update((filters) => ({ ...filters, period, from: '', to: '' }));
    this.picker.close();
  }
}

import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { Check } from '~/shared/models/result.model';
import { ReportSection, requirementRows, rowId } from '~/features/reports/utils/requirement-groups';
import { ChecksTableComponent } from '../checks-table/checks-table.component';

/** The checks of one part of a workload by requirement: one row each, open when something in it needs a look. */
@Component({
  selector: 'kronos-requirement-list',
  imports: [ChecksTableComponent, StatusIndicatorComponent],
  templateUrl: './requirement-list.component.html',
  styleUrls: ['../../styles/report.scss', './requirement-list.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class RequirementListComponent {
  readonly workload = input.required<string>();
  readonly section = input.required<ReportSection>();
  readonly checks = input.required<Check[]>();

  protected readonly found = computed(() => requirementRows(this.checks(), this.section()));
  protected readonly rowId = rowId;
}

import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { Infrastructure } from '~/shared/models/monitoring.model';
import { ExecutionResult } from '~/shared/models/result.model';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { SignsInWordsPipe } from '~/features/reports/pipes/signs-in-words.pipe';
import { foundText } from '~/features/reports/utils/check-text';
import {
  blocksOf,
  endedLabel,
  isRace,
  matchRows,
  secondsOf,
} from '~/features/reports/utils/execution-figures';
import { clockTime, timeZoneAt } from '~/features/reports/utils/report-time';
import { countsInWords } from '~/features/reports/utils/requirement-groups';
import { ChecksTableComponent } from '../checks-table/checks-table.component';
import { InfrastructureDetailsComponent } from '../infrastructure-details/infrastructure-details.component';

/** The check whose result names what the audit reported as stored. */
const AUDIT_CHECK = 'reconciliation.audit-complete';

/** The evidence of one workload: every check, the stored records, the conditions of the test and the raw numbers. */
@Component({
  selector: 'kronos-report-appendix',
  imports: [
    ChecksTableComponent,
    DatePipe,
    InfrastructureDetailsComponent,
    MeasuredPipe,
    SignsInWordsPipe,
    StatusIndicatorComponent,
  ],
  templateUrl: './report-appendix.component.html',
  styleUrls: ['../../styles/report.scss', './report-appendix.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ReportAppendixComponent {
  readonly execution = input.required<ExecutionResult>();
  /** Null until the portal has answered. */
  readonly infrastructure = input<Infrastructure | null>(null);
  /** Whether it has what is the same for every workload of the run, such as the configuration of the resources. */
  readonly explained = input(true);

  protected readonly race = computed(() => isRace(this.execution().workload));
  /** How many checks have each status. Not applicable is counted apart, never as passed. */
  protected readonly checkCounts = computed(() => countsInWords(this.execution().checks));
  protected readonly records = computed(() => matchRows(this.execution()));
  /** What the audit reported as stored, in the words of the worker. */
  protected readonly stored = computed(() => {
    const audit = this.execution().checks.find(({ id }) => id === AUDIT_CHECK);
    return audit ? foundText(audit.actual) : null;
  });
  protected readonly series = computed(() =>
    this.race() ? [] : secondsOf(this.execution().metrics),
  );
  protected readonly blocks = computed(() => blocksOf(this.series()));
  protected readonly ended = computed(() => endedLabel(this.execution().metrics));
  protected readonly noAnswer = computed(
    () => this.execution().metrics?.total.outcomes.UNKNOWN ?? 0,
  );
  /** "GMT+7", or null for a result without recorded times. */
  protected readonly timeZone = computed(() => {
    const start = this.execution().timing?.measuredFrom;
    return start ? timeZoneAt(start) : null;
  });

  /** When a second of the load was, or null when that is not recorded. */
  protected time(second: number): string | null {
    const start = this.execution().timing?.measuredFrom;
    return start ? clockTime(Date.parse(start), second) : null;
  }
}

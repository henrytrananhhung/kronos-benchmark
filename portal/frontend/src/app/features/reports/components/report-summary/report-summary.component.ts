import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { OfficialStatus } from '~/shared/models/monitoring.model';
import { RunResult } from '~/shared/models/result.model';
import { Verdict } from '~/shared/models/run.model';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { SignsInWordsPipe } from '~/features/reports/pipes/signs-in-words.pipe';
import { warnedShortfall } from '~/features/reports/utils/delivery-share';
import { findingsOf } from '~/features/reports/utils/requirement-groups';
import { OfficialRecordComponent } from '../official-record/official-record.component';

const MEANINGS: Record<Verdict, string> = {
  PASS: 'The evaluated business requirements are satisfied: no business rule was broken, and all evidence of what was stored is there.',
  FAIL: 'The evidence confirms that the application broke at least one agreed business rule.',
  INCOMPLETE:
    'Evidence is missing, so Kronos cannot judge. No broken rule was proven: this is neither a pass nor a proven failure of the application.',
  INVALID:
    'A limitation of the workload or of the measurement must be investigated before the numbers say anything about the application. It is not a failure of the application, and the cause is not yet known.',
};

/** The verdict of a run, what it means, and everything that a reader must know before any number. */
@Component({
  selector: 'kronos-report-summary',
  imports: [
    MeasuredPipe,
    MessageComponent,
    OfficialRecordComponent,
    SignsInWordsPipe,
    StatusIndicatorComponent,
  ],
  templateUrl: './report-summary.component.html',
  styleUrls: ['../../styles/report.scss', './report-summary.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ReportSummaryComponent {
  readonly report = input.required<RunResult>();
  /** Beside the verdict, which it never changes. Null until the portal has answered. */
  readonly official = input<OfficialStatus | null>(null);
  /** The HTML ID of the part of the report that somebody wants to see. */
  readonly jump = output<string>();

  protected readonly meaning = computed(() => MEANINGS[this.report().verdict] ?? '');
  protected readonly several = computed(() => this.report().executions.length > 1);

  /** Everything that failed or could not be judged, before anything else, with a way to its row. */
  protected readonly failures = computed(() => {
    const findings = findingsOf(this.report().executions);
    if (findings.length === 0) {
      return null;
    }
    const failed = findings.some(({ status }) => status === 'FAIL');
    const open = findings.some(({ status }) => status !== 'FAIL');
    return {
      findings,
      heading: !failed
        ? 'What could not be judged'
        : open
          ? 'What failed or could not be judged'
          : 'What failed',
    };
  });

  /**
   * Workloads with a large shortfall that the worker reported without changing the verdict, so that a passed business
   * correctness is never read as the whole load.
   */
  protected readonly shortfalls = computed(() =>
    this.report().executions.flatMap((execution) => {
      const delivery = warnedShortfall(execution);
      return delivery ? [{ id: execution.workload.id, ...delivery }] : [];
    }),
  );
}

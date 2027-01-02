import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { ExecutionResult } from '~/shared/models/result.model';
import { statusesOf } from '~/shared/utils/error-statuses';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { warnedShortfall } from '~/features/reports/utils/delivery-share';
import { BLOCK_SECONDS, keyFigures } from '~/features/reports/utils/execution-figures';
import { amount } from '~/features/reports/utils/resource-metrics';

/** What was measured, at one glance: cards for one workload, a table to compare several. Nothing is averaged or judged. */
@Component({
  selector: 'kronos-key-figures',
  imports: [MeasuredPipe, StatusIndicatorComponent],
  templateUrl: './key-figures.component.html',
  styleUrls: ['../../styles/report.scss', './key-figures.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class KeyFiguresComponent {
  readonly executions = input.required<ExecutionResult[]>();
  /** The HTML ID of the part of the report that somebody wants to see. */
  readonly jump = output<string>();

  protected readonly openingSeconds = BLOCK_SECONDS;
  /** One error among very many requests keeps a share above zero. */
  protected readonly amount = amount;
  protected readonly rows = computed(() =>
    this.executions().map((execution) => ({
      ...keyFigures(execution),
      measured: execution.metrics !== null,
      shortfall: warnedShortfall(execution) !== null,
    })),
  );
  /** The only workload of this run, for the cards. */
  protected readonly single = computed(() => (this.rows().length === 1 ? this.rows()[0] : null));
  /** Whether a latency can end at the acceptance, and whether the time until such work was finished is known as well. */
  protected readonly later = computed(() => this.rows().some((row) => row.finishesLater));
  protected readonly finished = computed(() => this.rows().some((row) => row.finishedP95 !== null));
  protected readonly unanswered = computed(() => this.rows().some(({ noAnswer }) => noAnswer > 0));
  /** "HTTP 503, HTTP 500": the statuses of the errors of a single workload, each once. */
  protected readonly statuses = computed(() => {
    const total = this.executions()[0]?.metrics?.total;
    const found = [...statusesOf(total, 'CAPACITY_ERROR'), ...statusesOf(total, 'TECHNICAL_ERROR')];
    // The same status can mean too much load in one response and something else in another.
    return [...new Set(found.map(({ status }) => `HTTP ${status}`))].join(', ');
  });
}

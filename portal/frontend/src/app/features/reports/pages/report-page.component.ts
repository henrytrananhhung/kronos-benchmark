import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { catchError, of, switchMap } from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { RunsService } from '../../../core/services/runs.service';
import { GuideLinkComponent } from '../../../shared/components/guide-link/guide-link.component';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../shared/components/status-indicator/status-indicator.component';
import { MIX_INITIALS } from '../../../shared/models/operations';
import { Verdict } from '../../../shared/models/run.model';
import { MixPipe } from '../../../shared/pipes/mix.pipe';
import { ChecksTableComponent } from '../components/checks-table/checks-table.component';
import { ExecutionReportComponent } from '../components/execution-report/execution-report.component';
import { ExecutionResult, RunResult } from '../../../shared/models/result.model';
import { ResultsService } from '../../../core/services/results.service';

const MEANINGS: Record<Verdict, string> = {
  PASS: 'No rule was broken, and all evidence is there.',
  FAIL: 'At least one rule was broken, and there is proof for it.',
  INCOMPLETE: 'No broken rule was proven, but evidence is missing. This is not a pass.',
  INVALID: 'Kronos did not send the agreed load, so the result says nothing about the application.',
};

/** The result of one run, made for reading on the screen and on paper. */
@Component({
  selector: 'kronos-report-page',
  imports: [
    ChecksTableComponent,
    DatePipe,
    DecimalPipe,
    ExecutionReportComponent,
    GuideLinkComponent,
    MatButtonModule,
    MessageComponent,
    MixPipe,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './report-page.component.html',
  styleUrl: './report-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportPageComponent {
  private readonly results = inject(ResultsService);
  protected readonly runs = inject(RunsService);
  protected readonly initials = MIX_INITIALS;

  /** From the address. */
  readonly runId = input.required<string>();

  protected readonly result = signal<RunResult | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly meaning = computed(() => {
    const result = this.result();
    return result ? (MEANINGS[result.verdict] ?? '') : '';
  });

  constructor() {
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.results.find(runId).pipe(
            catchError((error: unknown) => {
              this.error.set(toApiError(error));
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((result) => this.result.set(result));
  }

  protected brokenRules(execution: ExecutionResult): number {
    return execution.checks.filter((check) => check.status === 'FAIL').length;
  }

  protected print(): void {
    window.print();
  }
}

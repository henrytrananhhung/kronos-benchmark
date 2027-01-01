import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  Signal,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ApiError } from '~/core/services/api-error';
import { MessageComponent } from '~/shared/components/message/message.component';
import { ProblemComponent } from '~/shared/components/problem/problem.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary } from '~/shared/models/application.model';
import { Preset, StartCondition, StartReadiness } from '~/shared/models/run.model';
import { LARGE_DIALOG } from '~/shared/utils/dialogs';
import { PortalCall } from '~/shared/utils/portal-call';
import { PRESETS } from '~/features/benchmark/utils/presets';
import {
  blockers,
  CONDITION_STATES,
  endsByItself,
  inState,
  isMonitoring,
  placeOf,
} from '~/features/benchmark/utils/readiness';

export interface ReadinessDialogData {
  application: ApplicationSummary;
  preset: Preset;
  /** The state of the page, so that both always show the same. The window asks when it is null. */
  readiness: Signal<StartReadiness | null>;
  /** Asks the backend for the page, and with `again` has the access to Google Cloud checked again when that is needed. */
  ask: (again: boolean) => Observable<StartReadiness>;
  /** Why the backend has just refused a start. */
  refusal: ApiError | null;
}

/** Gives 'MONITORING' when somebody wants to correct the monitoring, which has its own dialog. */
export function explainReadiness(
  dialog: MatDialog,
  data: ReadinessDialogData,
): Observable<'MONITORING' | undefined> {
  return dialog
    .open<ReadinessDialogComponent, ReadinessDialogData, 'MONITORING'>(ReadinessDialogComponent, {
      ...LARGE_DIALOG,
      data,
      width: '44rem',
    })
    .afterClosed();
}

/** Who has to act, when it is not the person who reads it. */
const WHO = {
  YOU: null,
  OWNER: 'The owner of the application can correct it.',
  ADMINISTRATOR: 'An administrator of Kronos has to do it.',
};

/**
 * Everything that Kronos looks at before a start: first what stops it, with the way to correct it, then what is only
 * worth knowing. The backend decides; this only shows its answer.
 */
@Component({
  selector: 'kronos-readiness-dialog',
  imports: [
    DatePipe,
    MatButtonModule,
    MatDialogModule,
    MessageComponent,
    ProblemComponent,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './readiness-dialog.component.html',
  styleUrl: './readiness-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReadinessDialogComponent {
  private readonly data = inject<ReadinessDialogData>(MAT_DIALOG_DATA);
  protected readonly application = this.data.application;
  protected readonly preset = PRESETS.find(({ id }) => id === this.data.preset)!;
  protected readonly refusal = signal(this.data.refusal);
  protected readonly readiness = this.data.readiness;
  private readonly call = new PortalCall();
  protected readonly busy = this.call.busy;
  protected readonly error = this.call.error;

  protected readonly states = CONDITION_STATES;
  protected readonly who = WHO;
  protected readonly placeOf = placeOf;
  private readonly blocking = computed(() => this.pick(blockers));
  protected readonly waiting = computed(() => endsByItself(this.blocking()));
  /** What needs attention or explanation, the most important first. */
  protected readonly groups = computed(() =>
    [
      {
        title: this.waiting() ? 'Waiting for' : 'To do before it can start',
        conditions: this.blocking(),
      },
      {
        title: 'Warnings, they do not stop the start',
        conditions: this.pick((all) => inState(all, 'WARNING')),
      },
      { title: 'Optional', conditions: this.pick((all) => inState(all, 'OPTIONAL')) },
    ].filter(({ conditions }) => conditions.length > 0),
  );
  protected readonly fulfilled = computed(() => this.pick((all) => inState(all, 'READY')));
  protected readonly title = computed(() => {
    if (this.refusal()) {
      return 'The benchmark was not started';
    }
    const readiness = this.readiness();
    if (!readiness) {
      return 'Can this benchmark start?';
    }
    return readiness.ready ? 'This benchmark can start' : 'This benchmark cannot start yet';
  });
  /** Whether other benchmarks of the application are possible in the meantime. */
  protected readonly onlyMonitoring = computed(
    () => this.blocking().length > 0 && this.blocking().every(isMonitoring),
  );

  constructor() {
    if (this.readiness() === null) {
      this.ask(false);
    }
  }

  protected checkAgain(): void {
    this.refusal.set(null);
    this.ask(true);
  }

  private ask(again: boolean): void {
    // The page shows the answer, and this window with it.
    this.call.send(this.data.ask(again), () => undefined);
  }

  private pick(from: (readiness: StartReadiness) => StartCondition[]): StartCondition[] {
    const readiness = this.readiness();
    return readiness ? from(readiness) : [];
  }
}

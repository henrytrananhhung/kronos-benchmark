import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { map, timer } from 'rxjs';
import { BusyWith, WorkerStatus } from '../../models/run.model';
import { MessageComponent } from '../message/message.component';
import { KINDS, stageLabel } from '../run-progress/run-progress.component';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';

export interface BusyNotice {
  heading: string;
  /** Null when the person may not learn which run it is. */
  run: BusyWith | null;
  /** The run whose progress the person may follow, or null. */
  follow: string | null;
}

/**
 * What to say while Kronos is busy, seen from a page about one application or about all of them. The backend decides
 * what the person may learn about the run; this only words it.
 */
export function busyNotice(
  worker: WorkerStatus | null,
  applicationId: string | null | undefined,
  exceptRunId: string | null | undefined,
): BusyNotice | null {
  // A run that the person may follow counts too, also before the worker has reported it as busy.
  if (!worker?.busy && !worker?.activeRunId) {
    return null;
  }
  const run = worker.busyWith ?? null;
  if (run && run.runId === exceptRunId) {
    return null;
  }
  if (!run) {
    const follow =
      worker.activeRunId && worker.activeRunId !== exceptRunId ? worker.activeRunId : null;
    return {
      heading: follow ? 'A benchmark is running' : 'Kronos is busy with another benchmark',
      run: null,
      follow,
    };
  }
  const follow = run.yours || worker.activeRunId === run.runId ? run.runId : null;
  if (run.yours) {
    return {
      heading: run.queued ? 'Your benchmark is waiting to start' : 'Your benchmark is running',
      run,
      follow,
    };
  }
  const who = run.startedBy ?? 'Another person';
  const what = run.applicationId === applicationId ? 'this application' : run.applicationName;
  return {
    heading: `${who} ${run.queued ? 'has a benchmark waiting for' : 'is running a benchmark of'} ${what}`,
    run,
    follow,
  };
}

/** "3 min 12 s" */
export function elapsed(fromIso: string, now: number): string {
  const seconds = Math.max(0, Math.floor((now - Date.parse(fromIso)) / 1_000));
  const minutes = Math.floor(seconds / 60);
  return minutes === 0 ? `${seconds} s` : `${minutes} min ${seconds % 60} s`;
}

/**
 * A banner while a benchmark waits or runs, because only one can run at a time. Starting stays disabled where it is
 * used, and the page updates by itself when the run has ended.
 */
@Component({
  selector: 'kronos-busy-notice',
  imports: [DatePipe, MatButtonModule, MessageComponent, RouterLink, StatusIndicatorComponent],
  templateUrl: './busy-notice.component.html',
  styleUrl: './busy-notice.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BusyNoticeComponent {
  readonly worker = input<WorkerStatus | null>(null);
  /** The application of the page, or null on a page about all applications. */
  readonly applicationId = input<string | null | undefined>(null);
  /** A run that the page shows anyway. */
  readonly exceptRunId = input<string | null | undefined>(null);
  /** What the person can do meanwhile. */
  readonly meanwhile = input('This page updates by itself when it has ended.');

  private readonly now = toSignal(timer(0, 1_000).pipe(map(() => Date.now())), {
    initialValue: Date.now(),
  });
  protected readonly notice = computed(() =>
    busyNotice(this.worker(), this.applicationId(), this.exceptRunId()),
  );
  protected readonly since = computed(() => {
    const run = this.notice()?.run;
    return run ? elapsed(run.requestedAt, this.now()) : null;
  });
  protected readonly stageLabel = stageLabel;
  protected readonly kinds = KINDS;
}
